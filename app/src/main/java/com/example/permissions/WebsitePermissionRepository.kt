package com.example.permissions

import com.example.database.WebsitePermissionDao
import com.example.database.WebsitePermissionEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

/**
 * Level B Website Permission Repository.
 *
 * Strictly enforces:
 * - Exact normalized origin matching (scheme + hostname + port).
 * - Complete isolation between Normal mode (Room DB) and Incognito mode (in-memory only).
 * - Automatic expiration of session-only ("Allow this visit") grants on tab close/origin change.
 * - Never logs sensitive permission grants in plain text.
 */
class WebsitePermissionRepository(
    private val dao: WebsitePermissionDao,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    // Session-only grants scoped by tabId -> (origin -> (type -> state))
    private val normalSessionGrants =
        ConcurrentHashMap<String, ConcurrentHashMap<String, ConcurrentHashMap<WebsitePermissionType, PermissionState>>>()

    // Incognito grants are strictly in-memory, never persisted to Room
    private val incognitoStore =
        ConcurrentHashMap<String, ConcurrentHashMap<WebsitePermissionType, WebsitePermissionEntity>>()

    private val _incognitoPermissions = MutableStateFlow<List<WebsitePermissionEntity>>(emptyList())
    val incognitoPermissions: StateFlow<List<WebsitePermissionEntity>> = _incognitoPermissions.asStateFlow()

    val allPersistentPermissions: Flow<List<WebsitePermissionEntity>> = dao.observeAll()

    fun observePermissionsForOrigin(rawUrlOrOrigin: String): Flow<List<WebsitePermissionEntity>> {
        val origin = OriginNormalizer.normalizeOrigin(rawUrlOrOrigin).orEmpty()
        return dao.observeByOrigin(origin)
    }

    suspend fun cleanupSessionAndExpiredOnStartup() {
        dao.deleteAllSessionOnly()
        dao.deleteExpired(clock())
    }

    suspend fun resolvePermissionState(
        rawOrigin: String?,
        type: WebsitePermissionType,
        tabId: String,
        isIncognito: Boolean
    ): PermissionState {
        val origin = OriginNormalizer.normalizeOrigin(rawOrigin) ?: return PermissionState.BLOCK
        if (type.requiresSecureOrigin && !OriginNormalizer.isSecureOrigin(origin)) {
            return PermissionState.BLOCK
        }

        if (isIncognito) {
            val incogEntry = incognitoStore[origin]?.get(type)
            if (incogEntry != null) {
                val expires = incogEntry.expiresAt
                if (expires != null && expires <= clock()) {
                    incognitoStore[origin]?.remove(type)
                    publishIncognitoSnapshot()
                } else {
                    return PermissionState.fromRaw(incogEntry.permissionState)
                }
            }
            return type.defaultState
        }

        // Check tab-scoped session grant ("Allow this visit") first
        val sessionState = normalSessionGrants[tabId]?.get(origin)?.get(type)
        if (sessionState != null) {
            return sessionState
        }

        // Check persistent Room database by exact normalized origin
        val stored = dao.getPermission(origin, type.name)
        if (stored != null) {
            val expires = stored.expiresAt
            if (expires != null && expires <= clock()) {
                dao.deleteByOriginAndType(origin, type.name)
                return type.defaultState
            }
            return PermissionState.fromRaw(stored.permissionState)
        }

        return type.defaultState
    }

    suspend fun getEffectiveSitePermissions(
        rawOrigin: String?,
        tabId: String,
        isIncognito: Boolean
    ): Map<WebsitePermissionType, PermissionState> {
        val origin = OriginNormalizer.normalizeOrigin(rawOrigin) ?: return emptyMap()
        return WebsitePermissionType.entries.associateWith { type ->
            resolvePermissionState(origin, type, tabId, isIncognito)
        }
    }

    suspend fun saveUserDecision(
        rawOrigin: String?,
        type: WebsitePermissionType,
        decision: PermissionDecision,
        tabId: String,
        isIncognito: Boolean
    ) {
        val origin = OriginNormalizer.normalizeOrigin(rawOrigin) ?: return
        if (type.requiresSecureOrigin && !OriginNormalizer.isSecureOrigin(origin)) {
            return
        }
        val now = clock()
        val state = when (decision) {
            PermissionDecision.ALLOW_THIS_VISIT,
            PermissionDecision.ALLOW_WHILE_USING -> PermissionState.ALLOW
            PermissionDecision.BLOCK -> PermissionState.BLOCK
        }

        if (isIncognito) {
            // Incognito permissions NEVER touch Room Database
            val originMap = incognitoStore.getOrPut(origin) { ConcurrentHashMap() }
            originMap[type] = WebsitePermissionEntity(
                origin = origin,
                permissionType = type.name,
                permissionState = state.name,
                createdAt = now,
                updatedAt = now,
                expiresAt = null,
                sessionOnly = true
            )
            publishIncognitoSnapshot()
            return
        }

        if (decision == PermissionDecision.ALLOW_THIS_VISIT) {
            val tabMap = normalSessionGrants.getOrPut(tabId) { ConcurrentHashMap() }
            val originMap = tabMap.getOrPut(origin) { ConcurrentHashMap() }
            originMap[type] = PermissionState.ALLOW
            // Also record sessionOnly row in Room with short lifecycle cleaned on tab close/startup
            val existing = dao.getPermission(origin, type.name)
            dao.upsert(
                WebsitePermissionEntity(
                    id = existing?.id ?: 0L,
                    origin = origin,
                    permissionType = type.name,
                    permissionState = PermissionState.ALLOW.name,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now,
                    expiresAt = now + SESSION_MAX_TTL_MS,
                    sessionOnly = true
                )
            )
            return
        }

        // Persistent decision ("Allow while using this website" or "Block")
        normalSessionGrants[tabId]?.get(origin)?.remove(type)
        val existing = dao.getPermission(origin, type.name)
        dao.upsert(
            WebsitePermissionEntity(
                id = existing?.id ?: 0L,
                origin = origin,
                permissionType = type.name,
                permissionState = state.name,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
                expiresAt = null,
                sessionOnly = false
            )
        )
    }

    suspend fun setPermissionState(
        rawOrigin: String?,
        type: WebsitePermissionType,
        state: PermissionState,
        tabId: String? = null,
        isIncognito: Boolean = false
    ) {
        val origin = OriginNormalizer.normalizeOrigin(rawOrigin) ?: return
        if (type.requiresSecureOrigin && state == PermissionState.ALLOW && !OriginNormalizer.isSecureOrigin(origin)) {
            return
        }
        val now = clock()

        if (isIncognito) {
            val originMap = incognitoStore.getOrPut(origin) { ConcurrentHashMap() }
            if (state == type.defaultState) {
                originMap.remove(type)
            } else {
                originMap[type] = WebsitePermissionEntity(
                    origin = origin,
                    permissionType = type.name,
                    permissionState = state.name,
                    createdAt = now,
                    updatedAt = now,
                    expiresAt = null,
                    sessionOnly = true
                )
            }
            publishIncognitoSnapshot()
            return
        }

        if (tabId != null) {
            normalSessionGrants[tabId]?.get(origin)?.remove(type)
        }
        if (state == PermissionState.ASK && type.supportsAskState) {
            dao.deleteByOriginAndType(origin, type.name)
        } else {
            val existing = dao.getPermission(origin, type.name)
            dao.upsert(
                WebsitePermissionEntity(
                    id = existing?.id ?: 0L,
                    origin = origin,
                    permissionType = type.name,
                    permissionState = state.name,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now,
                    expiresAt = null,
                    sessionOnly = false
                )
            )
        }
    }

    suspend fun resetOrigin(rawOrigin: String?, isIncognito: Boolean = false) {
        val origin = OriginNormalizer.normalizeOrigin(rawOrigin) ?: return
        if (isIncognito) {
            incognitoStore.remove(origin)
            publishIncognitoSnapshot()
            return
        }
        normalSessionGrants.values.forEach { it.remove(origin) }
        dao.deleteByOrigin(origin)
    }

    suspend fun blockAllForOrigin(rawOrigin: String?, isIncognito: Boolean = false) {
        val origin = OriginNormalizer.normalizeOrigin(rawOrigin) ?: return
        WebsitePermissionType.entries.forEach { type ->
            setPermissionState(origin, type, PermissionState.BLOCK, isIncognito = isIncognito)
        }
    }

    suspend fun resetAllPersistentPermissions() {
        normalSessionGrants.clear()
        dao.clearAll()
    }

    suspend fun expireSessionForTab(tabId: String, oldOrigin: String? = null) {
        if (oldOrigin != null) {
            val normalized = OriginNormalizer.normalizeOrigin(oldOrigin)
            if (normalized != null) {
                val removed = normalSessionGrants[tabId]?.remove(normalized)
                removed?.keys?.forEach { type ->
                    val stored = dao.getPermission(normalized, type.name)
                    if (stored?.sessionOnly == true) {
                        dao.deleteByOriginAndType(normalized, type.name)
                    }
                }
            }
        } else {
            val tabOrigins = normalSessionGrants.remove(tabId)
            tabOrigins?.forEach { (origin, types) ->
                types.keys.forEach { type ->
                    val stored = dao.getPermission(origin, type.name)
                    if (stored?.sessionOnly == true) {
                        dao.deleteByOriginAndType(origin, type.name)
                    }
                }
            }
        }
    }

    fun clearIncognitoPermissions() {
        incognitoStore.clear()
        publishIncognitoSnapshot()
    }

    private fun publishIncognitoSnapshot() {
        val flattened = incognitoStore.values.flatMap { it.values }
        _incognitoPermissions.update { flattened }
    }

    companion object {
        private const val SESSION_MAX_TTL_MS = 6L * 60L * 60L * 1000L // 6 hours hard cap
    }
}
