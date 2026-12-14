package dev.josh.helferle.feature.todo.data

import dev.josh.helferle.feature.todo.domain.TodoPreferences
import platform.Foundation.NSUserDefaults

/** Not built or tested yet (no Mac). */
class IosTodoPreferences : TodoPreferences {
    private val defaults = NSUserDefaults.standardUserDefaults

    // boolForKey returns false when nothing is saved, so the stored value is "manual".
    override var sortByDate: Boolean
        get() = !defaults.boolForKey(MANUAL_ORDER)
        set(value) = defaults.setBool(!value, forKey = MANUAL_ORDER)

    private companion object {
        const val MANUAL_ORDER = "todo_manual_order"
    }
}
