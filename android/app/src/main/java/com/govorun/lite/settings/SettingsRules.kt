package com.govorun.lite.settings

import com.govorun.lite.shared.SharedBusiness
import org.json.JSONObject

internal object SettingsRules {
    fun evaluate(command: JSONObject): JSONObject = SharedBusiness.evaluate(
        JSONObject().put("operation", "settingsAction").put("command", command))
}
