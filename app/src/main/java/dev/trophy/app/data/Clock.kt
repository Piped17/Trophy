package dev.trophy.app.data

import java.util.UUID

fun interface Clock {
    fun now(): Long

    companion object {
        val System = Clock { java.lang.System.currentTimeMillis() }
    }
}

fun interface IdGenerator {
    fun newId(): String

    companion object {
        val Uuid = IdGenerator { UUID.randomUUID().toString() }
    }
}
