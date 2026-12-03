package com.example.dynamicisland.data

import android.content.Context
import android.content.SharedPreferences

class NetworkScriptPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("volbright_network_prefs", Context.MODE_PRIVATE)

    var simName: String
        get() = prefs.getString("sim_name", "SIM 1") ?: "SIM 1"
        set(value) = prefs.edit().putString("sim_name", value).apply()

    var networkMenuName: String
        get() = prefs.getString("network_menu_name", "Preferred network type") ?: "Preferred network type"
        set(value) = prefs.edit().putString("network_menu_name", value).apply()

    var network4gName: String
        get() = prefs.getString("network_4g_name", "4G") ?: "4G"
        set(value) = prefs.edit().putString("network_4g_name", value).apply()

    var network5gName: String
        get() = prefs.getString("network_5g_name", "5G") ?: "5G"
        set(value) = prefs.edit().putString("network_5g_name", value).apply()

    var is5GEnabled: Boolean
        get() = prefs.getBoolean("is_5g_enabled", true)
        set(value) = prefs.edit().putBoolean("is_5g_enabled", value).apply()
}
