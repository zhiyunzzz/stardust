package com.stardust.app.data.repository

/** The two data-layer deletion choices behind the UI's three-option dialog ("cancel" is a no-op). */
enum class StarDeleteMode {
    /** Mode A: keep every child by re-parenting it onto the deleted star's parent. */
    REPARENT_CHILDREN,

    /** Mode B: delete the star and its entire descendant subtree. */
    CASCADE_SUBTREE,
}
