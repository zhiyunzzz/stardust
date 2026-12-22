package com.stardust.app.data

/** Base type for rejected star-tree / focus data operations. */
open class StardustDataException(message: String) : RuntimeException(message)

/** Thrown when a move would make a star its own ancestor. The transaction rolls back. */
class CycleDetectedException(message: String) : StardustDataException(message)

/** Thrown when an operation references a star id that is not in the database. */
class StarNotFoundException(val starId: String, message: String = "Star not found: $starId") :
    StardustDataException(message)

/** Thrown when an optimistic-lock precondition does not match the stored row. */
class VersionConflictException(
    val starId: String,
    val expectedVersion: Int,
    val actualVersion: Int,
) : StardustDataException(
    "Version conflict for star $starId: expected $expectedVersion, actual $actualVersion",
)
