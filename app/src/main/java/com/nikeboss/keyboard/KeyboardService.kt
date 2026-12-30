package com.nikeboss.keyboard

import android.content.Context
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.concurrent.thread

class KeyboardService : InputMethodService() {

    private var keyboardView: KeyboardView? = null
    private var autoSpace = false // пробел поставлен после выбора подсказки
    private var lastCharWasSpace = false

    @Volatile private var ruDictionary: Dictionary? = null
    @Volatile private var enDictionary: Dictionary? = null
    private var suggestionViews: List<TextView> = emptyList()

    private val vibrator: Vibrator by lazy {
        getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }
    private val audio: AudioManager by lazy {
        getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    override fun onCreate() {
        super.onCreate()
        thread {
            ruDictionary = loadDictionary("dict_ru.txt")
            enDictionary = loadDictionary("dict_en.txt")
        }
    }

    private fun loadDictionary(name: String): Dictionary? = try {
        Dictionary(assets.open(name).bufferedReader().useLines { lines ->
            lines.filter { it.isNotBlank() }.toList()
        })
    } catch (e: java.io.IOException) {
        android.util.Log.e("NikeBossKeyboard", "Не загрузился $name", e)
        null
    }

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Полоска подсказок: высота постоянная, чтобы клавиши не прыгали
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#0A0A12"))
        }
        suggestionViews = List(3) {
            TextView(this).apply {
                gravity = Gravity.CENTER
                textSize = 17f
                maxLines = 1
                setTextColor(Color.parseColor("#E8E8F0"))
                setOnClickListener { _ -> commitSuggestion(text.toString()) }
                bar.addView(this, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
            }
        }

        val view = KeyboardView(this)
        keyboardView = view

        root.addView(bar, LinearLayout.LayoutParams.MATCH_PARENT, (40 * resources.displayMetrics.density).toInt())
        root.addView(view, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        autoSpace = false
        lastCharWasSpace = false
        keyboardView?.onShow()
        updateSuggestions()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        updateSuggestions()
    }

    /** Пароли, почта, адреса и числа: без подсказок и автозамены пробелов. */
    private fun isPlainTextField(): Boolean {
        val type = currentInputEditorInfo?.inputType ?: return false
        if ((type and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false
        return when (type and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_FILTER -> false
            else -> true
        }
    }

    fun needsCapital(): Boolean {
        val info = currentInputEditorInfo ?: return false
        val type = info.inputType
        if ((type and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false
        when (type and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_FILTER -> return false
        }
        val ic = currentInputConnection ?: return false
        val before = ic.getTextBeforeCursor(16, 0)?.toString() ?: return false

        if (before.isEmpty()) return true
        if (before.last() == '\n') return true

        val trimmed = before.trimEnd(' ', '\t')
        if (trimmed.length == before.length) return false
        if (trimmed.isEmpty()) return true
        return trimmed.last() in ".!?…\n"
    }

    fun onKeyPress(code: Int, feedback: Boolean = true) {
        val ic = currentInputConnection ?: return
        if (feedback) giveFeedback()

        val hadAutoSpace = autoSpace
        autoSpace = false

        when (code) {
            KeyboardView.KEY_DELETE -> {
                lastCharWasSpace = false
                deleteBackward(ic)
            }
            KeyboardView.KEY_ENTER -> {
                lastCharWasSpace = false
                sendEnter(ic)
            }
            KeyboardView.KEY_SPACE -> {
                if (hadAutoSpace) {
                    lastCharWasSpace = true
                } else if (lastCharWasSpace && isPlainTextField() &&
                    TextRules.isDoubleSpacePeriod(ic.getTextBeforeCursor(2, 0) ?: "")
                ) {
                    ic.beginBatchEdit()
                    ic.deleteSurroundingText(1, 0)
                    ic.commitText(". ", 1)
                    ic.endBatchEdit()
                    lastCharWasSpace = false
                } else {
                    ic.commitText(" ", 1)
                    lastCharWasSpace = true
                }
            }
            else -> if (code > 0) {
                lastCharWasSpace = false
                val text = String(Character.toChars(code))
                if (hadAutoSpace && TextRules.isPunctuation(text[0]) &&
                    ic.getTextBeforeCursor(1, 0)?.toString() == " "
                ) {
                    // "слово " + "," превращается в "слово, "
                    ic.beginBatchEdit()
                    ic.deleteSurroundingText(1, 0)
                    ic.commitText("$text ", 1)
                    ic.endBatchEdit()
                    autoSpace = true
                } else {
                    ic.commitText(text, 1)
                }
            }
        }

        updateSuggestions()
        keyboardView?.syncShift(needsCapital())
        if (code == KeyboardView.KEY_ENTER) {
            keyboardView?.postDelayed({ keyboardView?.syncShift(needsCapital()) }, 120)
        }
    }

    fun onTextCommit(text: String, feedback: Boolean = true) {
        val ic = currentInputConnection ?: return
        if (feedback) giveFeedback()
        autoSpace = false
        lastCharWasSpace = false
        ic.commitText(text, 1)
        updateSuggestions()
    }

    private fun updateSuggestions() {
        val before = currentInputConnection?.getTextBeforeCursor(48, 0) ?: ""
        val word = if (isPlainTextField()) TextRules.currentWord(before) else ""
        val cyrillic = word.any { it in 'а'..'я' || it in 'А'..'Я' || it == 'ё' || it == 'Ё' }
        val dictionary = if (cyrillic) ruDictionary else enDictionary
        val words = dictionary?.suggest(word).orEmpty().map { TextRules.matchCase(word, it) }
        suggestionViews.forEachIndexed { i, view -> view.text = words.getOrNull(i) ?: "" }
    }

    private fun commitSuggestion(suggestion: String) {
        val ic = currentInputConnection ?: return
        if (suggestion.isEmpty()) return
        giveFeedback()
        val typed = TextRules.currentWord(ic.getTextBeforeCursor(48, 0) ?: "")
        ic.beginBatchEdit()
        ic.deleteSurroundingText(typed.length, 0)
        ic.commitText("$suggestion ", 1)
        ic.endBatchEdit()
        autoSpace = true
        lastCharWasSpace = false
        updateSuggestions()
        keyboardView?.syncShift(needsCapital())
    }

    private fun giveFeedback() {
        val prefs = getSharedPreferences("nikeboss_keyboard", Context.MODE_PRIVATE)
        if (prefs.getBoolean("vibration", true)) {
            try {
                if (vibrator.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vibrator.vibrate(VibrationEffect.createOneShot(20, VibrationEffect.DEFAULT_AMPLITUDE))
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(20)
                    }
                }
            } catch (e: Exception) { }
        }
        if (prefs.getBoolean("sound", true)) {
            try {
                audio.playSoundEffect(AudioManager.FX_KEY_CLICK, 0.5f)
            } catch (e: Exception) { }
        }
    }

    private fun deleteBackward(ic: InputConnection) {
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
            return
        }
        val info = currentInputEditorInfo
        val isTerminal = info?.packageName?.contains("termux") == true || info?.inputType == InputType.TYPE_NULL
        if (isTerminal) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
        } else {
            val before = ic.getTextBeforeCursor(2, 0)
            val n = if (before != null && before.isNotEmpty() && before.last() == '\uFE0F') 2 else 1
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                ic.deleteSurroundingTextInCodePoints(n, 0)
            } else {
                ic.deleteSurroundingText(n, 0)
            }
        }
    }

    private fun sendEnter(ic: InputConnection) {
        val info: EditorInfo? = currentInputEditorInfo
        val imeOptions = info?.imeOptions ?: EditorInfo.IME_ACTION_NONE
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        val noEnterAction = (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        if (!noEnterAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action)
        } else {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        }
    }
}
