package app.fluffy.voice.ui

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.fluffy.voice.R
import app.fluffy.voice.service.requestDictionaryTile
import app.fluffy.voice.transcriber.DictionaryRuleEditor
import app.fluffy.voice.ui.design.FluffyTheme
import app.fluffy.voice.util.AppLog
import app.fluffy.voice.util.HomePreferences
import app.fluffy.voice.util.Prefs

class DictionaryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val saved = Prefs.getDictionary(this)
        val initial = if (saved.isBlank()) {
            getString(R.string.dict_starter_template)
        } else {
            saved
        }
        setContent {
            FluffyTheme {
                DictionaryScreen(
                    initialText = initial,
                    initialSavedText = saved,
                    regexEnabled = app.fluffy.voice.util.DictionaryRegexPrefs.read(this),
                    onRegexEnabled = { app.fluffy.voice.util.DictionaryRegexPrefs.write(this, it) },
                    initialPhonetic = Prefs.dictationPhonetics(this),
                    onPhonetic = { Prefs.setDictationPhonetics(this, it) },
                    initialEnabled = Prefs.isDictionaryEnabled(this),
                    initialShowOnHome = HomePreferences.showDictionaryOnHome(this),
                    onBack = ::finish,
                    onAddTile = { requestDictionaryTile() },
                    onEnabled = {
                        Prefs.setDictionaryEnabled(this, it)
                        AppLog.log(this, "Dictionary enabled=$it")
                    },
                    onShowOnHome = {
                        HomePreferences.setShowDictionaryOnHome(this, it)
                        AppLog.log(this, "Dictionary home shortcut visible=$it")
                    },
                    onSave = ::saveAndClose,
                    onQuickSave = { previous, updated -> saveDictionary(previous, updated, showConfirmation = false) },
                )
            }
        }
    }

    private fun saveAndClose(expected: String, value: String) {
        if (saveDictionary(expected, value)) finish()
    }

    private fun saveDictionary(expected: String, value: String, showConfirmation: Boolean = true): Boolean {
        val current = try { DictionaryRuleEditor.saveIfCurrent(this, expected, value) }
        catch (_: Exception) {
            Toast.makeText(this, R.string.dict_invalid, Toast.LENGTH_LONG).show()
            return false
        }
        if (!current) {
            if (showConfirmation) Toast.makeText(this, R.string.dict_changed_externally, Toast.LENGTH_LONG).show()
            return false
        }
        if (showConfirmation) Toast.makeText(this, R.string.dict_saved, Toast.LENGTH_SHORT).show()
        AppLog.log(this, "Dictionary saved")
        return true
    }

}
