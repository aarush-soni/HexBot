package com.hexbot.app.brain

/**
 * What HexBot answers. [text] is shown on screen, [speech] is spoken aloud,
 * and [expectReply] means HexBot asked a question and is waiting for yes/no or more details.
 */
data class Reply(
    val text: String,
    val speech: String = text,
    val expectReply: Boolean = false,
)
