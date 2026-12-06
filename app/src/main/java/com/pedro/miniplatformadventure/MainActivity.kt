package com.pedro.miniplatformadventure

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.switchmaterial.SwitchMaterial

class MainActivity : AppCompatActivity() {

    private var selectedPhase = 1
    private lateinit var textPhaseValue: TextView
    private lateinit var textRecord: TextView
    private lateinit var switchTilt: SwitchMaterial
    private lateinit var switchSound: SwitchMaterial

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        textPhaseValue = findViewById(R.id.textPhaseValue)
        textRecord = findViewById(R.id.textRecord)
        switchTilt = findViewById(R.id.switchTilt)
        switchSound = findViewById(R.id.switchSound)

        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        selectedPhase = prefs.getInt(KEY_SELECTED_PHASE, 1).coerceIn(1, MAX_PHASE)
        switchTilt.isChecked = prefs.getBoolean(KEY_TILT, false)
        switchSound.isChecked = prefs.getBoolean(KEY_SOUND, true)

        updatePhaseLabel()
        updateRecordLabel()

        findViewById<Button>(R.id.buttonPhasePrev).setOnClickListener {
            if (selectedPhase > 1) {
                selectedPhase--
                updatePhaseLabel()
                savePrefs()
            }
        }

        findViewById<Button>(R.id.buttonPhaseNext).setOnClickListener {
            if (selectedPhase < MAX_PHASE) {
                selectedPhase++
                updatePhaseLabel()
                savePrefs()
            }
        }

        switchTilt.setOnCheckedChangeListener { _, _ -> savePrefs() }
        switchSound.setOnCheckedChangeListener { _, _ -> savePrefs() }

        findViewById<Button>(R.id.buttonPlay).setOnClickListener {
            savePrefs()
            val intent = Intent(this, GameActivity::class.java)
            intent.putExtra(EXTRA_PHASE, selectedPhase)
            intent.putExtra(EXTRA_TILT, switchTilt.isChecked)
            intent.putExtra(EXTRA_SOUND, switchSound.isChecked)
            startActivity(intent)
        }

        findViewById<Button>(R.id.buttonHowToPlay).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(R.string.how_to_play_title)
                .setMessage(R.string.how_to_play_message)
                .setPositiveButton(R.string.ok, null)
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        updateRecordLabel()
    }

    private fun updatePhaseLabel() {
        textPhaseValue.text = "$selectedPhase / $MAX_PHASE"
    }

    private fun updateRecordLabel() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val record = prefs.getInt(KEY_RECORD, 0)
        textRecord.text = "Recorde: $record"
    }

    private fun savePrefs() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        prefs.edit()
            .putInt(KEY_SELECTED_PHASE, selectedPhase)
            .putBoolean(KEY_TILT, switchTilt.isChecked)
            .putBoolean(KEY_SOUND, switchSound.isChecked)
            .apply()
    }

    companion object {
        const val PREFS_NAME = "mini_platform_prefs"
        const val KEY_RECORD = "record"
        const val KEY_SELECTED_PHASE = "selected_phase"
        const val KEY_TILT = "tilt_enabled"
        const val KEY_SOUND = "sound_enabled"
        const val EXTRA_PHASE = "extra_phase"
        const val EXTRA_TILT = "extra_tilt"
        const val EXTRA_SOUND = "extra_sound"
        const val MAX_PHASE = 3
    }
}
