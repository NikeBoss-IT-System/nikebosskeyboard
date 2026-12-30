package com.nikeboss.keyboard

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.SeekBar
import android.widget.Switch

class KeyboardSettings : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.settings)

        val prefs = getSharedPreferences("nikeboss_keyboard", Context.MODE_PRIVATE)

        val vibSwitch = findViewById<Switch>(R.id.switch_vibration)
        val soundSwitch = findViewById<Switch>(R.id.switch_sound)
        val heightSeek = findViewById<SeekBar>(R.id.seek_height)

        val tokenField = findViewById<EditText>(R.id.edit_nova_token)
        tokenField.setText(prefs.getString("nova_token", ""))
        findViewById<Button>(R.id.button_save_token).setOnClickListener {
            prefs.edit().putString("nova_token", tokenField.text.toString().trim()).apply()
            android.widget.Toast.makeText(this, "Сохранено", android.widget.Toast.LENGTH_SHORT).show()
        }

        val urlField = findViewById<EditText>(R.id.edit_nova_url)
        urlField.setText(prefs.getString("nova_url", "").orEmpty().ifEmpty { NovaClient.DEFAULT_URL })
        findViewById<Button>(R.id.button_save_url).setOnClickListener {
            prefs.edit().putString("nova_url", urlField.text.toString().trim()).apply()
            android.widget.Toast.makeText(this, "Сохранено", android.widget.Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.button_clear_words).setOnClickListener {
            prefs.edit().remove("user_words").apply()
            android.widget.Toast.makeText(this, "Мои слова стёрты", android.widget.Toast.LENGTH_SHORT).show()
        }

        vibSwitch.isChecked = prefs.getBoolean("vibration", true)
        soundSwitch.isChecked = prefs.getBoolean("sound", true)
        heightSeek.progress = prefs.getInt("height", 60).coerceIn(45, 85) - 45

        findViewById<Button>(R.id.button_enable).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        findViewById<Button>(R.id.button_choose).setOnClickListener {
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        }

        vibSwitch.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("vibration", isChecked).apply()
        }
        soundSwitch.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("sound", isChecked).apply()
        }
        heightSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                prefs.edit().putInt("height", progress + 45).apply()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
    }
}
