package com.example.glmrootagent.core.glm

import kotlinx.coroutines.flow.Flow

interface GlmClient {
    fun chat(
        messages: List<ChatMessage>,
        tools: List<AgentToolDefinition>
    ): Flow<GlmStreamResult>
}

data class AgentToolDefinition(
    val name: String,
    val description: String,
    val parametersJsonSchema: String
)
