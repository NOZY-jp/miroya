package jp.nozy.miroya.ui.permission

import android.content.Context

/**
 * 権限案内を初回だけ出すための完了フラグ（仕様 §1）。
 *
 * 端末内に保存し、2 回目以降は一覧のバナーから開く。
 */
interface FirstRunStore {
    fun isPermissionsShown(): Boolean
    fun markPermissionsShown()
}

class SharedPreferencesFirstRunStore(context: Context) : FirstRunStore {

    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun isPermissionsShown(): Boolean = prefs.getBoolean(KEY_PERMISSIONS_SHOWN, false)

    override fun markPermissionsShown() {
        prefs.edit().putBoolean(KEY_PERMISSIONS_SHOWN, true).apply()
    }

    private companion object {
        const val FILE = "miroya_ui"
        const val KEY_PERMISSIONS_SHOWN = "permissions_shown"
    }
}

/** テスト用。 */
class InMemoryFirstRunStore(private var shown: Boolean = false) : FirstRunStore {
    override fun isPermissionsShown(): Boolean = shown
    override fun markPermissionsShown() {
        shown = true
    }
}
