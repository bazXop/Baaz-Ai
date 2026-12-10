package com.baaz.ai
data class ChatMessage(
    val role: Role,
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
) {
    enum class Role { USER, BAAZ, SYSTEM }
}
