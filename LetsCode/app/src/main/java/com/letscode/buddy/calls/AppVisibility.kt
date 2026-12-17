package com.letscode.buddy.calls

/** Tracks whether the UI is currently in the foreground so alarms can ring in-app or notify. */
object AppVisibility {
    @Volatile
    var resumed: Boolean = false
}
