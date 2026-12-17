package com.example.ai.orchestrator

data class ToolCallRequest(
    val toolName: String,
    val arguments: Map<String, String>
)

data class ToolExecutionResult(
    val toolName: String,
    val success: Boolean,
    val outputSummary: String,
    val rawData: Any? = null
)
