package com.example.coinkeeper.profile

import android.content.Context
import com.example.coinkeeper.data.local.Owners

/** The active phone user is deliberately device-local and is never included in LAN snapshots. */
object ProfileStore {
    private const val PREFS = "coinkeeper_profile"
    private const val KEY_OWNER = "active_owner"

    fun getOwner(context: Context): String? = context
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(KEY_OWNER, null)
        ?.takeIf { Owners.valid(it) }

    fun setOwner(context: Context, owner: String) {
        require(owner == Owners.SASHA || owner == Owners.DASHA)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_OWNER, owner)
            .apply()
    }

    fun currentOwner(context: Context): String = getOwner(context) ?: Owners.SASHA
}
