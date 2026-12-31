package com.nikeboss.keyboard

import android.content.Context
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.SuggestionSpan
import android.widget.ScrollView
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
    @Volatile private var spellChecker: SpellChecker? = null

    private val main = Handler(Looper.getMainLooper())
    private var novaPanel: LinearLayout? = null
    private var userWords = UserWords()
    private var correction: Pair<String, String>? = null // что набрано и чем заменено
    private val clips = ArrayList<String>() // только в памяти, на диск не пишется

    private var novaRequest = 0 // растёт при отмене и смене поля: старые ответы выбрасываются

    private val vibrator: Vibrator by lazy {
        getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }
    private val audio: AudioManager by lazy {
        getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    override fun onCreate() {
        super.onCreate()
        (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
            .addPrimaryClipChangedListener { rememberClip() }
        loadUserWords()
        thread {
            ruDictionary = loadDictionary("dict_ru.txt")
            enDictionary = loadDictionary("dict_en.txt")
            spellChecker = try {
                SpellChecker(assets.open("spell_ru.bin").use { it.readBytes() })
            } catch (e: java.io.IOException) {
                null
            }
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
            setBackgroundColor(Color.parseColor("#0B1A2E"))
        }
        val nova = barText("⊞", Color.parseColor("#F2F2F7")) { showMenu() }
        bar.addView(nova, LinearLayout.LayoutParams((44 * resources.displayMetrics.density).toInt(), -1))
        suggestionViews = List(3) {
            TextView(this).apply {
                gravity = Gravity.CENTER
                textSize = 17f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                setPadding(6, 0, 6, 0)
                setTextColor(Color.parseColor("#E8E8F0"))
                setOnClickListener { _ -> commitSuggestion(text.toString()) }
                bar.addView(this, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
            }
        }

        val view = KeyboardView(this)
        keyboardView = view

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#12263F"))
            visibility = View.GONE
        }
        novaPanel = panel
        root.addView(panel, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)

        val emoji = barText("😊", Color.WHITE) { keyboardView?.toggleEmoji() }
        bar.addView(emoji, LinearLayout.LayoutParams((40 * resources.displayMetrics.density).toInt(), -1))

        root.addView(bar, LinearLayout.LayoutParams.MATCH_PARENT, (46 * resources.displayMetrics.density).toInt())
        root.addView(view, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        autoSpace = false
        lastCharWasSpace = false
        closeNova()
        correction = null
        rememberClip()
        loadUserWords() // в настройках слова могли стереть
        keyboardView?.onShow(numericMode())
        updateSuggestions()
    }

    override fun onFinishInput() {
        super.onFinishInput()
        closeNova()
    }

    private fun numericMode(): KeyboardView.Numeric {
        val type = currentInputEditorInfo?.inputType ?: return KeyboardView.Numeric.NONE
        return when (type and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_PHONE -> KeyboardView.Numeric.PHONE
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_DATETIME -> KeyboardView.Numeric.NUMBER
            else -> KeyboardView.Numeric.NONE
        }
    }

    /** Для умных попаданий. В паролях и почте выключено. */
    fun nextLetterWeights(russian: Boolean): Map<Char, Float> {
        if (!isPlainTextField()) return emptyMap()
        val word = TextRules.currentWord(currentInputConnection?.getTextBeforeCursor(48, 0) ?: "")
        return (if (russian) ruDictionary else enDictionary)?.nextLetters(word).orEmpty()
    }

    /** Автозамена опечатки. Знаки препинания и грамматику не трогаем. */
    private fun autoCorrect(ic: InputConnection): Pair<String, String>? {
        if (!isPlainTextField()) return null
        val before = ic.getTextBeforeCursor(48, 0)?.toString() ?: return null
        val word = TextRules.currentWord(before)
        if (word.length < 4 || word.drop(1).any { it.isUpperCase() } || userWords.isKnown(word)) return null
        // слово с большой буквы в середине фразы скорее всего имя
        val head = before.dropLast(word.length).trimEnd()
        if (word[0].isUpperCase() && head.isNotEmpty() && head.last() !in ".!?…") return null
        val russian = word.lowercase().any { it in 'а'..'я' || it == 'ё' }
        val known = if (russian) spellChecker?.isKnown(word) else enDictionary?.contains(word)
        if (known != false) return null
        val fix = (if (russian) ruDictionary else enDictionary)?.corrections(word)?.firstOrNull() ?: return null
        val result = TextRules.matchCase(word, fix)
        ic.beginBatchEdit()
        ic.deleteSurroundingText(word.length, 0)
        ic.commitText(result, 1)
        ic.endBatchEdit()
        return word to result
    }

    /** Стирание сразу после автозамены возвращает набранное. */
    private fun undoCorrection(ic: InputConnection, last: Pair<String, String>): Boolean {
        val (typed, replaced) = last
        val before = ic.getTextBeforeCursor(replaced.length, 0)?.toString() ?: return false
        if (before.dropLast(1) != replaced.takeLast(before.length - 1) || before.isEmpty()) return false
        val tail = ic.getTextBeforeCursor(replaced.length + 1, 0)?.toString() ?: return false
        if (!tail.dropLast(1).endsWith(replaced)) return false
        ic.beginBatchEdit()
        ic.deleteSurroundingText(replaced.length + 1, 0)
        ic.commitText(typed + tail.last(), 1)
        ic.endBatchEdit()
        repeat(2) { userWords.add(typed) } // больше это слово не исправляем
        prefs().edit().putStringSet("user_words", userWords.serialize()).apply()
        return true
    }

    private fun rememberClip() {
        val manager = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val clip = manager.primaryClip ?: return
        if (clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return
        val text = clip.getItemAt(0)?.text?.toString()?.takeIf { it.isNotBlank() && it.length <= 4000 } ?: return
        clips.remove(text)
        clips.add(0, text)
        while (clips.size > 20) clips.removeAt(clips.size - 1)
    }

    /** Закреплённые тексты переживают перезапуск, остальные только в памяти. */
    private fun pinned(): List<String> {
        val json = org.json.JSONArray(prefs().getString("pinned", "[]"))
        return List(json.length()) { json.getString(it) }
    }

    private fun savePinned(list: List<String>) =
        prefs().edit().putString("pinned", org.json.JSONArray(list).toString()).apply()

    private fun showMenu() = showPanel(
        "С Новым годом! 🎄",
        listOf(
            "Nova AI" to { showNovaActions() },
            "Буфер" to { showClipboard() },
            "❄ Снег" to {
                prefs().edit().putBoolean("snow", !prefs().getBoolean("snow", true)).apply()
                closeNova()
                keyboardView?.invalidate()
                Unit
            },
            "Смайлы" to { closeNova(); keyboardView?.toggleEmoji(); Unit },
            "Настройки" to {
                closeNova()
                startActivity(android.content.Intent(this, KeyboardSettings::class.java)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        )
    )

    /** Буфер занимает всё место клавиатуры, чтобы тексты было видно и удобно нажимать. */
    private fun showClipboard() {
        rememberClip()
        val panel = novaPanel ?: return
        val keys = keyboardView ?: return
        val height = keys.height
        panel.removeAllViews()
        val dp = resources.displayMetrics.density
        val white = Color.parseColor("#F4FAFF")
        val accent = Color.parseColor("#8FD0FF")

        val header = LinearLayout(this)
        header.addView(barText("← Назад", accent) { closeNova() })
        header.addView(barText("📋 Буфер", white) {}, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(barText("Очистить", accent) { clips.clear(); showClipboard() })
        panel.addView(header)

        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val pins = pinned()
        (pins + clips.filter { it !in pins }).forEach { clip ->
            val isPinned = clip in pins
            val row = LinearLayout(this).apply {
                setBackgroundColor(Color.parseColor(if (isPinned) "#2C4A73" else "#1B3050"))
            }
            val body = barText(clip.take(200), white) { onTextCommit(clip); closeNova() }
            body.maxLines = 3
            body.ellipsize = android.text.TextUtils.TruncateAt.END
            body.gravity = Gravity.CENTER_VERTICAL
            row.addView(body, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(barText(if (isPinned) "📌" else "📍", accent) {
                savePinned(if (isPinned) pins - clip else pins + clip)
                showClipboard()
            })
            row.addView(barText("✕", accent) {
                clips.remove(clip)
                savePinned(pins - clip)
                showClipboard()
            })
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = (6 * dp).toInt() })
        }
        if (list.childCount == 0) list.addView(barText("Скопируй текст, и он появится здесь", white) {})

        // высота: клавиши минус строка заголовка
        val body = ScrollView(this).apply { addView(list) }
        panel.addView(body, -1, if (height > 0) height - (44 * dp).toInt() else (220 * dp).toInt())
        panel.visibility = View.VISIBLE
        keys.visibility = View.GONE
    }

    private fun prefs() = getSharedPreferences("nikeboss_keyboard", Context.MODE_PRIVATE)

    private fun loadUserWords() {
        userWords = UserWords(prefs().getStringSet("user_words", null).orEmpty())
    }

    /** Запоминает незнакомое словарям слово. Пароли и режим инкогнито не учитываются. */
    private fun learnWord(ic: InputConnection) {
        if (!isPlainTextField()) return
        val options = currentInputEditorInfo?.imeOptions ?: 0
        if (options and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0) return
        val word = TextRules.currentWord(ic.getTextBeforeCursor(48, 0) ?: "")
        if (word.length < 3) return
        userWords.add(word)
        prefs().edit().putStringSet("user_words", userWords.serialize()).apply()
    }

    /** Подчёркивает неизвестное русское слово перед курсором. */
    private fun markMisspelled(ic: InputConnection) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !isPlainTextField()) return
        val checker = spellChecker ?: return
        val word = TextRules.currentWord(ic.getTextBeforeCursor(48, 0) ?: "")
        if (!TextRules.shouldSpellCheck(word) || checker.isKnown(word) || userWords.isKnown(word)) return
        val fixes = ruDictionary?.corrections(word).orEmpty().map { TextRules.matchCase(word, it) }
        val marked = SpannableString(word)
        marked.setSpan(
            SuggestionSpan(this, fixes.toTypedArray(), SuggestionSpan.FLAG_MISSPELLED),
            0, word.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        ic.beginBatchEdit()
        ic.deleteSurroundingText(word.length, 0)
        ic.commitText(marked, 1)
        ic.endBatchEdit()
    }

    // ───────────────────────── Nova AI ─────────────────────────

    private fun barText(label: String, color: Int, onClick: () -> Unit) = TextView(this).apply {
        text = label
        gravity = Gravity.CENTER
        textSize = 15f
        setTextColor(color)
        val p = (10 * resources.displayMetrics.density).toInt()
        setPadding(p, p, p, p)
        setOnClickListener { onClick() }
    }

    private fun closeNova() {
        novaRequest++
        novaPanel?.removeAllViews()
        novaPanel?.visibility = View.GONE
        keyboardView?.visibility = View.VISIBLE
    }

    private fun showPanel(message: String, buttons: List<Pair<String, () -> Unit>>) {
        val panel = novaPanel ?: return
        panel.removeAllViews()
        val text = barText(message, Color.parseColor("#E8E8F0")) {}
        val scroll = ScrollView(this).apply { addView(text) }
        val maxHeight = (96 * resources.displayMetrics.density).toInt()
        panel.addView(scroll, -1, if (message.length > 90) maxHeight else -2)
        // крупные кнопки по три в ряд
        val dp = resources.displayMetrics.density
        (buttons + ("✕ Закрыть" to { closeNova() })).chunked(3).forEach { group ->
            val row = LinearLayout(this)
            group.forEach { (label, action) ->
                val button = barText(label, Color.parseColor("#F4FAFF"), action)
                button.setBackgroundColor(Color.parseColor("#2C4A73"))
                row.addView(button, LinearLayout.LayoutParams(0, (48 * dp).toInt(), 1f).apply {
                    setMargins((3 * dp).toInt(), (3 * dp).toInt(), (3 * dp).toInt(), (3 * dp).toInt())
                })
            }
            panel.addView(row)
        }
        panel.visibility = View.VISIBLE
    }

    private fun showNovaActions() {
        val token = getSharedPreferences("nikeboss_keyboard", Context.MODE_PRIVATE)
            .getString("nova_token", "").orEmpty()
        if (!isPlainTextField()) return showPanel("В этом поле Nova отключена", emptyList())
        if (token.isEmpty()) return showPanel("Впиши токен Nova в настройках клавиатуры", emptyList())

        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        val source = selected.ifEmpty { ic.getTextBeforeCursor(2000, 0)?.toString().orEmpty() }
        if (source.isBlank()) return showPanel("Сначала напиши или выдели текст", emptyList())

        fun action(prompt: String): () -> Unit = {
            askNova(token, "$prompt Верни только результат без пояснений.\n\n$source", source, selected.isNotEmpty())
        }
        showPanel(
            "Текст уйдёт на сервер Nova и в сторонние нейросети",
            listOf(
                "Исправить" to action("Исправь ошибки и знаки препинания, не меняя смысл."),
                "Вежливее" to action("Перепиши вежливее."),
                "Спросить" to action("Ответь на это."),
                "→EN" to action("Переведи на английский."),
                "→RU" to action("Переведи на русский.")
            )
        )
    }

    private fun askNova(token: String, prompt: String, source: String, wasSelection: Boolean) {
        val request = ++novaRequest
        showPanel("Nova думает…", emptyList())
        thread {
            val url = NovaClient.address(
                getSharedPreferences("nikeboss_keyboard", Context.MODE_PRIVATE).getString("nova_url", ""))
            val result = runCatching { NovaClient.ask(url, token, prompt) }
            main.post {
                if (request != novaRequest) return@post
                result.onSuccess { reply ->
                    showPanel(reply, listOf("Вставить" to { insertNova(reply, source, wasSelection) }))
                }.onFailure {
                    val reason = if (it is java.net.UnknownHostException) {
                        "адрес сервера не найден. Проверь его в настройках клавиатуры"
                    } else it.message
                    showPanel("Не получилось: $reason", emptyList())
                }
            }
        }
    }

    /** Заменяет исходный текст, только если он всё ещё на месте. */
    private fun insertNova(reply: String, source: String, wasSelection: Boolean) {
        val ic = currentInputConnection ?: return
        val current = if (wasSelection) ic.getSelectedText(0) else ic.getTextBeforeCursor(source.length, 0)
        if (current?.toString() != source) {
            return showPanel("Текст изменился, ничего не заменено", emptyList())
        }
        ic.beginBatchEdit()
        if (!wasSelection) ic.deleteSurroundingText(source.length, 0)
        ic.commitText(reply, 1)
        ic.endBatchEdit()
        closeNova()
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
        // отмена доступна только следующим нажатием после замены
        val last = correction
        correction = null
        if (code == KeyboardView.KEY_DELETE && last != null && undoCorrection(ic, last)) {
            lastCharWasSpace = false
            updateSuggestions()
            return
        }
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
                if (!hadAutoSpace && !lastCharWasSpace) {
                    correction = autoCorrect(ic)
                    learnWord(ic)
                    markMisspelled(ic)
                }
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
                    if (TextRules.isPunctuation(text[0])) {
                        correction = autoCorrect(ic)
                        learnWord(ic)
                        markMisspelled(ic)
                    }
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

    fun moveCursor(steps: Int) {
        val ic = currentInputConnection ?: return
        autoSpace = false
        lastCharWasSpace = false
        correction = null
        repeat(kotlin.math.abs(steps)) {
            // у края текста стрелка увела бы фокус из поля
            val next = if (steps < 0) ic.getTextBeforeCursor(1, 0) else ic.getTextAfterCursor(1, 0)
            if (next.isNullOrEmpty()) return
            sendDownUpKeyEvents(
                if (steps < 0) android.view.KeyEvent.KEYCODE_DPAD_LEFT else android.view.KeyEvent.KEYCODE_DPAD_RIGHT
            )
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
        val found = dictionary?.suggest(word).orEmpty()
        val own = userWords.suggest(word)
        val words = (own + found).ifEmpty {
            if (userWords.isKnown(word)) emptyList() else dictionary?.corrections(word).orEmpty()
        }.distinct().take(3).map { TextRules.matchCase(word, it) }
            .let { list -> if (list.sumOf { it.length } > 26) list.take(2) else list }
        suggestionViews.forEachIndexed { i, view ->
            val suggestion = words.getOrNull(i) ?: ""
            view.text = suggestion
            view.typeface = if (i == 0) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
            view.textSize = if (suggestion.length > 9) 15f else 17f
            // пустые ячейки не занимают место, длинное слово получает больше
            view.visibility = if (suggestion.isEmpty()) View.GONE else View.VISIBLE
            (view.layoutParams as LinearLayout.LayoutParams).weight = (suggestion.length + 2).toFloat()
            view.requestLayout()
        }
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
