package com.nikeboss.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

class KeyboardView(context: Context) : View(context) {

    companion object {
        const val KEY_DELETE = -1
        const val KEY_ENTER = -2
        const val KEY_SPACE = -3
        const val KEY_SHIFT = -4
        const val KEY_LANG = -5

        private const val PREFS = "nikeboss_keyboard"
        private const val PREF_LANG_RU = "lang_ru"
        private const val PREF_EMOJI_RECENT = "emoji_recent"
        private const val LONG_PRESS_MS = 350L
        private const val EMOJI_COLS = 8
        private const val EMOJI_RECENT_MAX = 32

        private val COLOR_BG = Color.parseColor("#0B1A2E")
        private val COLOR_KEY = Color.parseColor("#1B3050")
        private val COLOR_SPECIAL = Color.parseColor("#2C4A73")
        private val COLOR_PRESSED = Color.parseColor("#4A75A8")
        private val COLOR_TEXT = Color.parseColor("#F4FAFF")
        private val COLOR_HINT = Color.parseColor("#A9C8E8")
        private val COLOR_ENTER = Color.parseColor("#CDEBFF")
        private val COLOR_PURPLE = Color.parseColor("#3D8BD9")
        private val COLOR_BLUE = Color.parseColor("#00D4FF")
        private val COLOR_RED = Color.parseColor("#FF2E4C")
    }

    private enum class Kind { CHAR, SHIFT, DELETE, ENTER, SPACE, LANG, SYMBOLS, LETTERS, MORE, NUMPAD, SPACER }

    private val snowPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        .apply { color = Color.WHITE; alpha = 70 }

    override fun draw(canvas: Canvas) {
        super.draw(canvas)
        if (!context.getSharedPreferences("nikeboss_keyboard", Context.MODE_PRIVATE).getBoolean("snow", true)) return
        if (width == 0 || height == 0) return
        val time = SystemClock.uptimeMillis() / 1000f
        for (i in 0 until 28) {
            val size = (1.2f + i % 3) * dp
            val y = (i * 53f * dp + time * (8f + i % 5 * 4f) * dp) % height
            val x = (i * 0.618f % 1f) * width + kotlin.math.sin(time + i) * 8f * dp
            canvas.drawCircle(x, y, size, snowPaint)
        }
        postInvalidateDelayed(66)
    }

    enum class Numeric { NONE, NUMBER, PHONE }

    private var numeric = Numeric.NONE

    private enum class ShiftState { OFF, ONCE, LOCK }

    private class Key(val kind: Kind, val label: String = "", val weight: Float = 1f) {
        val rect = RectF()
    }

    private val ruRows = listOf(
        listOf("й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з", "х"),
        listOf("ф", "ы", "в", "а", "п", "р", "о", "л", "д", "ж", "э"),
        listOf("я", "ч", "с", "м", "и", "т", "ь", "б", "ю")
    )
    private val enRows = listOf(
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
        listOf("z", "x", "c", "v", "b", "n", "m")
    )
    private val symPages = listOf(
        listOf(
            "1 2 3 4 5 6 7 8 9 0",
            "& # ₽ % _ - + ( ) /",
            "@ * \" ' : ; ! ?"
        ),
        listOf(
            "1 2 3 4 5 6 7 8 9 0",
            "× ÷ ^ √ ∆ - + < > =",
            "α ° • | { } [ ]"
        )
    )

    private fun alts(s: String) = s.split(" ")

    // Дополнительные символы по долгому нажатию (первый из них виден на клавише символов)
    private val extraAlts = mapOf(
        "." to alts("! ? : ; … -"), "," to alts("; :"),
        "a" to alts("à á â ä ã å"), "e" to alts("è é ê ë"), "i" to alts("ì í î ï"),
        "o" to alts("ò ó ô ö õ"), "u" to alts("ù ú û ü"), "c" to alts("ç"), "n" to alts("ñ"),
        "е" to alts("ё"), "ь" to alts("ъ"),
        "1" to alts("¹ ½ ⅓ ¼"), "2" to alts("² ⅔"), "3" to alts("³ ¾"), "4" to alts("⁴"),
        "5" to alts("⁵ ⅝"), "6" to alts("⁶"), "7" to alts("⁷ ⅞"), "8" to alts("⁸"), "9" to alts("⁹"), "0" to alts("⁰ ∅"),
        "&" to alts("§"), "#" to alts("№"), "₽" to alts("$ € £ ¥ ₸"), "%" to alts("‰"), "_" to alts("-"),
        "-" to alts("— –"), "+" to alts("±"), "(" to alts("< [ {"), ")" to alts("> ] }"), "/" to alts("\\"),
        "@" to alts("~"), "*" to alts("… ★"), "\"" to alts("“ ” « » „"), "'" to alts("‘ ’ `"),
        ":" to alts("{"), ";" to alts("}"), "!" to alts("¡"), "?" to alts("¿"),
        "×" to alts("✕ ·"), "÷" to alts("⁄"), "^" to alts("↑ ↓ ← →"), "√" to alts("∛ ∞"), "∆" to alts("∑ ∏ ∫"),
        "<" to alts("≤ «"), ">" to alts("≥ »"), "=" to alts("≠ ≈"),
        "α" to alts("π β γ μ Ω"), "°" to alts("∅ ℃ ℉"), "•" to alts("© ® ™ ●"),
        "|" to alts("¦"), "{" to alts("⟨"), "}" to alts("⟩"), "[" to alts("「"), "]" to alts("」")
    )

    // ───────────────────────── смайлы ─────────────────────────
    // Вкладка 0 это недавние, остальные вкладки берутся из emojiSets (на 1 меньше значков)

    private val emojiIcons = listOf("🕘", "😀", "👋", "\u2764\uFE0F", "🐶", "🍔", "📱")

    private val emojiSets: List<List<String>> = listOf(
        parseEmoji("😀 😃 😄 😁 😆 😅 😂 🤣 😊 😇 🙂 🙃 😉 😌 😍 🥰 😘 😗 😙 😚 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🤫 🤔 🤐 🤨 😐 😑 😶 😏 😒 🙄 😬 🤥 😔 😪 😴 😷 🤒 🤕 🤢 🤮 🤧 🥵 🥶 🥴 😵 🤯 🤠 🥳 😎 🤓 🧐 😕 😟 🙁 😮 😯 😲 😳 🥺 😦 😧 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 😤 😡 😠 🤬 😈 👿 💀 💩 🤡 👻 👽 🤖 🥲 🥹 🫠 🫡 🤌 🫶 🤝 🙌 👏 🤞 🤟 🤙 💪 🧠 👀 🫣 🥸 😮‍💨"),
        parseEmoji("👍 👎 👌 \u270C\uFE0F 🤞 🤟 🤘 🤙 👈 👉 👆 👇 \u261D\uFE0F ✋ 🤚 🖖 👋 👏 🙌 👐 🤲 🤝 🙏 💪 👀 👂 👃 🧠 👄 💋 👅 🙈 🙉 🙊 🐶 🐱 🦊 🐻 🐼 🐨 🐯 🦁 🐸 🐵 🐧 🦉 🦄 🐝 🦋 🐢 🐙 🦖 🌵 🌴 🍀 🌸"),
        parseEmoji("\u2764\uFE0F 🧡 💛 💚 💙 💜 🖤 💔 \u2763\uFE0F 💕 💞 💓 💗 💖 💘 💝 💟 ✨ 🔥 💯 💥 💫 💦 💤 💢 ⭐ 🌟 🎉 🎊 🎁 🏆 🥇 🎯 ✅ ❌ ❓ ❗ ⚡ 🚀 🌈 🍏 🍌 🍉 🍇 🍓 🍒 🥝 🥑 🍕 🍔 🍟 🌭 🥪 🌮 🍣 🍜 🍩 🍪 🎂 ☕ 🧃"),
        parseEmoji("🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🐔 🐧 🐦 🐤 🦆 🦅 🦉 🐺 🐗 🐴 🦄 🐝 🐛 🦋 🐌 🐞 🐜 🐢 🐍 🐙 🦑 🦀 🐠 🐟 🐬 🐳 🐋 🦈 🐊 🐘 🦒 🐪 🐕 🐈 🌸 🌹 🌻 🌷 🌲 🌴 🍀 🍁 ⚽ 🏀 🏈 🎾 🏐 🎱 🏓 🥊 🎮 🕹 🎲 🎯 🎸 🎹 🎧 🏆 🥇 🚀 🚗 🏎 ✈"),
        parseEmoji("🍏 🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🍈 🍒 🍑 🍍 🥥 🥝 🍅 🥑 🍆 🥔 🥕 🌽 🥦 🍄 🥜 🍞 🥐 🧀 🍖 🍗 🥩 🍔 🍟 🍕 🌭 🌮 🌯 🥙 🍳 🍜 🍝 🍣 🍤 🍙 🍚 🍦 🍩 🍪 🎂 🍰 🍫 🍬 🍭 ☕ 🍵 🍺 🍻 🥂 🍷 🥃 🍸 🍹 🥤 💻 🖥 ⌨ 📱 🔋 🔌 💡 🔧 🔨 🔒 🔑 📦 📌 📎 ✏ 📚 💰 💳 ⏰ 🔔 📷"),
        parseEmoji("📱 💻 ⌚ 📷 🎧 🎮 🎬 🎵 🎶 📚 📌 📎 🔑 🔒 🔓 💡 🔋 💰 💳 💎 ⚽ 🏀 🏈 ⚾ 🎾 🏐 🚗 🚕 🚌 🚲 🏠 🌍 🌙 ⛄ ⏰ ⌛ 📅 📞 📧 🔔 👑 💼 🎒 👓 🎈 🎤 🎸 🎹 🎲 🧩 ✅ ❌ ❓ ❗ ⚠ 🚫 💯 🔥 ✨ ⭐ 💥 💤 💢 🖤 🤍 💜 💙 💚 💛 🧡 💔")
    )

    private val recents = ArrayList<String>()

    private fun parseEmoji(s: String): List<String> = s.trim().split(" ").filter { it.isNotEmpty() }

    private var isRussian = true
    private var symbols = false
    private var symbolsPage = 0
    private var spaceDownX = 0f
    private var spaceSwiped = false
    private var shift = ShiftState.OFF
    private var lastShiftTap = 0L

    private var rows: List<List<Key>> = emptyList()
    private val active = HashMap<Int, Key>() // id пальца -> нажатая клавиша

    private val dp = resources.displayMetrics.density
    private val pad = 5f * dp
    private val radius = 8f * dp
    private val barH = 0f         // верхняя панель теперь общая и живёт в сервисе
    private val slop = 8f * dp    // порог, после которого касание считается прокруткой

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * dp
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val tmpRect = RectF()

    // Верхняя панель и панель смайлов
    private val emojiGrid = RectF()
    private val abcRect = RectF()
    private val delRect = RectF()
    private val tabRects = Array(emojiIcons.size) { RectF() }
    private var tabsLeft = 0f
    private var tabW = 1f

    private var emojiMode = false
    private var emojiCat = 0
    private var emojiScroll = 0f
    private var emojiScrollStart = 0f
    private var emojiDownX = 0f
    private var emojiDownY = 0f
    private var emojiDragging = false
    private var emojiTouch = 0 // 0 нет, 1 сетка, 2 delete, 3 ABC, 4 вкладка
    private var emojiTabDown = -1

    // Долгое нажатие: меню выбора символа
    private var pendingKey: Key? = null
    private var pendingPointer = -1
    private var pendingX = 0f
    private var popupKey: Key? = null
    private var popupPointer = -1
    private var popupItems: List<String> = emptyList()
    private val popupRect = RectF()
    private var popupItemW = 0f
    private var popupSel = 0

    private val handler = Handler(Looper.getMainLooper())
    private val longPressRunnable = Runnable { showPopup() }

    // Автоповтор Delete при удержании
    private val repeatRunnable = object : Runnable {
        override fun run() {
            (context as? KeyboardService)?.onKeyPress(KEY_DELETE, feedback = false)
            handler.postDelayed(this, 50)
        }
    }

    init {
        setBackgroundColor(COLOR_BG)
        isRussian = prefs().getBoolean(PREF_LANG_RU, true)
        rows = buildRows()
        loadRecents()
    }

    private fun prefs() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ───────────────────────── раскладка ─────────────────────────

    private fun charKeys(labels: List<String>): List<Key> = labels.map { Key(Kind.CHAR, it) }

    private fun spacer(weight: Float) = Key(Kind.SPACER, weight = weight)

    private fun buildRows(): List<List<Key>> {
        val result = ArrayList<List<Key>>()
        if (numeric != Numeric.NONE) {
            val phone = numeric == Numeric.PHONE
            fun chars(s: String) = charKeys(s.split(" "))
            result.add(chars(if (phone) "1 2 3 +" else "1 2 3 -") + Key(Kind.DELETE, "⌫"))
            result.add(chars(if (phone) "4 5 6 -" else "4 5 6 +") + Key(Kind.SPACE))
            result.add(chars(if (phone) "7 8 9 ( )" else "7 8 9 / :"))
            result.add(chars(if (phone) "* 0 #" else ", 0 .") + Key(Kind.LETTERS, "ABC") + Key(Kind.ENTER, "↵"))
        } else if (symbols) {
            val page = symPages[symbolsPage]
            result.add(charKeys(page[0].split(" ")))
            result.add(charKeys(page[1].split(" ")))
            val more = Key(Kind.MORE, if (symbolsPage == 0) "=\\<" else "#1?")
            result.add(listOf(more) + charKeys(page[2].split(" ")) + Key(Kind.DELETE, "⌫"))
            result.add(
                listOf(
                    Key(Kind.LETTERS, "ABC", 1.4f),
                    Key(Kind.NUMPAD, "1234", 1.2f),
                    Key(Kind.CHAR, ","),
                    Key(Kind.SPACE, "", 4.2f),
                    Key(Kind.CHAR, "."),
                    Key(Kind.ENTER, "↵", 1.6f)
                )
            )
        } else {
            val letters = if (isRussian) ruRows else enRows
            result.add(charKeys(letters[0]))
            result.add(listOf(spacer(0.5f)) + charKeys(letters[1]) + spacer(0.5f))
            result.add(listOf(Key(Kind.SHIFT, "⇧", 1.4f)) + charKeys(letters[2]) + Key(Kind.DELETE, "⌫", 1.4f))
            result.add(
                listOf(
                    Key(Kind.SYMBOLS, "#1?", 1.4f),
                    Key(Kind.LANG, "", 1.2f),
                    Key(Kind.CHAR, ","),
                    Key(Kind.SPACE, "", 4.2f),
                    Key(Kind.CHAR, "."),
                    Key(Kind.ENTER, "↵", 1.6f)
                )
            )
        }
        return result
    }

    private fun layoutKeys() {
        if (width == 0 || height == 0 || rows.isEmpty()) return
        val w = width.toFloat()
        val h = height.toFloat() - barH
        val keyH = (h - pad * (rows.size + 1)) / rows.size

        rows.forEachIndexed { r, row ->
            val totalWeight = row.fold(0f) { acc, k -> acc + k.weight }
            val unit = (w - pad * (row.size + 1)) / totalWeight
            val top = barH + pad + r * (keyH + pad)
            var x = pad
            for (k in row) {
                val kw = unit * k.weight
                k.rect.set(x, top, x + kw, top + keyH)
                x += kw + pad
            }
        }
    }

    private fun layoutEmoji() {
        if (width == 0 || height == 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        val stripH = maxOf(44f * dp, (h - barH) * 0.18f)
        emojiGrid.set(0f, barH, w, h - stripH)

        val top = h - stripH + pad
        val bottom = h - pad
        val btnW = w * 0.14f
        abcRect.set(pad, top, pad + btnW, bottom)
        delRect.set(w - pad - btnW, top, w - pad, bottom)

        tabsLeft = abcRect.right + pad
        val tabsRight = delRect.left - pad
        tabW = (tabsRight - tabsLeft) / emojiIcons.size
        for (i in emojiIcons.indices) {
            tabRects[i].set(tabsLeft + i * tabW + pad / 2, top, tabsLeft + (i + 1) * tabW - pad / 2, bottom)
        }
    }

    private fun layoutAll() {
        layoutKeys()
        layoutEmoji()
    }

    private fun rebuild() {
        rows = buildRows()
        layoutKeys()
        invalidate()
    }

    /** Вызывается сервисом при каждом показе клавиатуры. */
    fun onShow(mode: Numeric) {
        numeric = mode
        symbols = false
        shift = ShiftState.OFF
        emojiMode = false
        emojiTouch = 0
        active.clear()
        stopRepeat()
        cancelKeyLongPress()
        closePopup()
        rebuild()
        requestLayout() // подхватить высоту из настроек
        (context as? KeyboardService)?.let { syncShift(it.needsCapital()) }
    }

    /** Сервис сообщает, нужна ли заглавная по тексту перед курсором. Caps Lock не трогаем. */
    fun syncShift(needCapital: Boolean) {
        if (shift == ShiftState.LOCK) return
        val target = if (needCapital) ShiftState.ONCE else ShiftState.OFF
        if (shift != target) {
            shift = target
            invalidate()
        }
    }

    // ───────────────────────── размеры и отрисовка ─────────────────────────

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val heightPercent = prefs().getInt("height", 60).coerceIn(45, 85) / 100f
        // в альбомной ориентации не даём клавиатуре закрыть весь экран
        val maxHeight = (resources.displayMetrics.heightPixels * 0.45f).toInt()
        val keysHeight = minOf((width * heightPercent).toInt(), maxHeight)
        setMeasuredDimension(width, keysHeight + barH.toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutAll()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (emojiMode) {
            drawEmojiPanel(canvas)
            return
        }
        val pressed = active.values
        for (row in rows) {
            for (k in row) {
                if (k.kind == Kind.SPACER) continue
                drawKey(canvas, k, pressed.contains(k))
            }
        }
        drawPopup(canvas)
    }

    private fun drawBtn(canvas: Canvas, r: RectF, label: String, fill: Int, sizeFactor: Float) {
        fillPaint.color = fill
        canvas.drawRoundRect(r, radius, radius, fillPaint)
        textPaint.color = COLOR_TEXT
        textPaint.textSize = r.height() * sizeFactor
        val cy = r.centerY() - (textPaint.descent() + textPaint.ascent()) / 2
        canvas.drawText(label, r.centerX(), cy, textPaint)
    }

    private fun drawKey(canvas: Canvas, k: Key, pressed: Boolean) {
        val special = k.kind != Kind.CHAR && k.kind != Kind.SPACE
        var fill = if (special) COLOR_SPECIAL else COLOR_KEY
        var textColor = COLOR_TEXT
        var stroke = 0

        when (k.kind) {
            Kind.ENTER -> {
                fill = COLOR_ENTER
                textColor = COLOR_BG
            }
            Kind.SHIFT -> {
                when (shift) {
                    ShiftState.ONCE -> fill = COLOR_PURPLE
                    ShiftState.LOCK -> {
                        fill = COLOR_PURPLE
                        stroke = COLOR_BLUE
                    }
                    ShiftState.OFF -> {}
                }
            }
            Kind.SPACE -> textColor = COLOR_HINT
            else -> {}
        }

        if (pressed) {
            if (k.kind != Kind.ENTER) fill = COLOR_PRESSED
            stroke = if (k.kind == Kind.DELETE) COLOR_RED else COLOR_BLUE
        }

        fillPaint.color = fill
        canvas.drawRoundRect(k.rect, radius, radius, fillPaint)
        if (stroke != 0) {
            strokePaint.color = stroke
            canvas.drawRoundRect(k.rect, radius, radius, strokePaint)
        }

        val label = when (k.kind) {
            Kind.CHAR -> if (!symbols && shift != ShiftState.OFF) k.label.uppercase() else k.label
            Kind.LANG -> "🌐"
            Kind.SPACE -> if (numeric != Numeric.NONE) "␣" else if (isRussian) "‹  Русский  ›" else "‹  English  ›"
            else -> k.label
        }
        if (label.isEmpty()) return

        textPaint.color = textColor
        textPaint.textSize = k.rect.height() * when {
            k.kind == Kind.ENTER && label == "↵" -> 0.7f
            label.length > 1 -> 0.3f
            else -> 0.4f
        }
        val centerY = k.rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2
        canvas.drawText(label, k.rect.centerX(), centerY, textPaint)

        hintFor(k)?.let { hint ->
            textPaint.color = COLOR_HINT
            textPaint.textSize = k.rect.height() * 0.22f
            canvas.drawText(hint, k.rect.right - 7f * dp, k.rect.top - textPaint.ascent() + 2f * dp, textPaint)
        }
    }

    private fun hintFor(k: Key): String? {
        if (k.kind != Kind.CHAR || numeric != Numeric.NONE) return null
        if (symbols) return if (k.label[0].isDigit() || k.label == "," || k.label == ".") null else extraAlts[k.label]?.firstOrNull()
        val idx = (if (isRussian) ruRows else enRows)[0].indexOf(k.label)
        return if (idx in 0..9) ((idx + 1) % 10).toString() else null
    }

    private fun drawPopup(canvas: Canvas) {
        if (popupKey == null || popupItems.isEmpty()) return

        fillPaint.color = COLOR_SPECIAL
        canvas.drawRoundRect(popupRect, radius, radius, fillPaint)
        strokePaint.color = COLOR_PURPLE
        canvas.drawRoundRect(popupRect, radius, radius, strokePaint)

        textPaint.textSize = popupRect.height() * 0.4f
        val cy = popupRect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2

        popupItems.forEachIndexed { i, s ->
            val left = popupRect.left + i * popupItemW
            if (i == popupSel) {
                fillPaint.color = COLOR_PURPLE
                tmpRect.set(
                    left + pad / 2, popupRect.top + pad / 2,
                    left + popupItemW - pad / 2, popupRect.bottom - pad / 2
                )
                canvas.drawRoundRect(tmpRect, radius, radius, fillPaint)
            }
            textPaint.color = COLOR_TEXT
            canvas.drawText(s, left + popupItemW / 2, cy, textPaint)
        }
    }

    private fun drawEmojiPanel(canvas: Canvas) {
        val list = currentEmojis()
        val cell = width.toFloat() / EMOJI_COLS

        canvas.save()
        canvas.clipRect(emojiGrid)
        if (list.isEmpty()) {
            textPaint.color = COLOR_TEXT
            textPaint.textSize = cell * 0.3f
            val cy = emojiGrid.centerY() - (textPaint.descent() + textPaint.ascent()) / 2
            canvas.drawText("Пока пусто", width / 2f, cy, textPaint)
        } else {
            textPaint.color = COLOR_TEXT
            textPaint.textSize = cell * 0.55f
            val cyOff = -(textPaint.descent() + textPaint.ascent()) / 2
            val first = (emojiScroll / cell).toInt()
            val last = ((emojiScroll + emojiGrid.height()) / cell).toInt() + 1
            for (r in first..last) {
                for (c in 0 until EMOJI_COLS) {
                    val i = r * EMOJI_COLS + c
                    if (i >= list.size) break
                    val cx = c * cell + cell / 2
                    val cy = emojiGrid.top + r * cell - emojiScroll + cell / 2 + cyOff
                    canvas.drawText(list[i], cx, cy, textPaint)
                }
            }
        }
        canvas.restore()

        // нижняя полоса: ABC, вкладки категорий, удалить
        drawBtn(canvas, abcRect, "ABC", if (emojiTouch == 3) COLOR_PRESSED else COLOR_SPECIAL, 0.36f)
        drawBtn(canvas, delRect, "⌫", if (emojiTouch == 2) COLOR_PRESSED else COLOR_SPECIAL, 0.42f)
        for (i in emojiIcons.indices) {
            val fill = when {
                emojiTouch == 4 && emojiTabDown == i -> COLOR_PRESSED
                i == emojiCat -> COLOR_PURPLE
                else -> COLOR_SPECIAL
            }
            drawBtn(canvas, tabRects[i], emojiIcons[i], fill, 0.5f)
        }
    }

    // ───────────────────────── смайлы: данные и действия ─────────────────────────

    private fun currentEmojis(): List<String> =
        if (emojiCat == 0) recents else emojiSets[emojiCat - 1]

    private fun loadRecents() {
        val s = prefs().getString(PREF_EMOJI_RECENT, "") ?: ""
        recents.clear()
        recents.addAll(s.split("|").filter { it.isNotEmpty() })
    }

    private fun addRecent(e: String) {
        recents.remove(e)
        recents.add(0, e)
        while (recents.size > EMOJI_RECENT_MAX) recents.removeAt(recents.size - 1)
        prefs().edit().putString(PREF_EMOJI_RECENT, recents.joinToString("|")).apply()
    }

    private fun maxEmojiScroll(): Float {
        val cell = width.toFloat() / EMOJI_COLS
        val rowsN = (currentEmojis().size + EMOJI_COLS - 1) / EMOJI_COLS
        return maxOf(0f, rowsN * cell - emojiGrid.height())
    }

    fun toggleEmoji() {
        emojiMode = !emojiMode
        active.clear()
        stopRepeat()
        cancelKeyLongPress()
        closePopup()
        emojiTouch = 0
        emojiScroll = 0f
        if (emojiMode) emojiCat = if (recents.isEmpty()) 1 else 0
        invalidate()
    }

    private fun tabIndexAt(x: Float): Int =
        ((x - tabsLeft) / tabW).toInt().coerceIn(0, emojiIcons.size - 1)

    private fun pickEmojiAt(x: Float, y: Float) {
        val list = currentEmojis()
        val cell = width.toFloat() / EMOJI_COLS
        val col = (x / cell).toInt().coerceIn(0, EMOJI_COLS - 1)
        val row = ((y - emojiGrid.top + emojiScroll) / cell).toInt()
        val idx = row * EMOJI_COLS + col
        if (row < 0 || idx !in list.indices) return
        val e = list[idx]
        // в «Недавних» порядок не меняем, чтобы смайлы не прыгали под пальцем
        if (emojiCat != 0) addRecent(e)
        (context as? KeyboardService)?.onTextCommit(e)
    }

    private fun onEmojiTouch(event: MotionEvent): Boolean {
        val service = context as? KeyboardService
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                emojiDownX = event.x
                emojiDownY = event.y
                emojiScrollStart = emojiScroll
                emojiDragging = false
                emojiTabDown = -1
                if (event.y < emojiGrid.bottom) {
                    emojiTouch = 1
                } else if (event.x <= abcRect.right + pad / 2) {
                    emojiTouch = 3
                } else if (event.x >= delRect.left - pad / 2) {
                    emojiTouch = 2
                    service?.onKeyPress(KEY_DELETE)
                    startRepeat()
                } else {
                    emojiTouch = 4
                    emojiTabDown = tabIndexAt(event.x)
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (emojiTouch == 1) {
                    val dy = event.y - emojiDownY
                    if (!emojiDragging && abs(dy) > slop) emojiDragging = true
                    if (emojiDragging) {
                        emojiScroll = (emojiScrollStart - dy).coerceIn(0f, maxEmojiScroll())
                        invalidate()
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                when (emojiTouch) {
                    1 -> if (!emojiDragging) pickEmojiAt(emojiDownX, emojiDownY)
                    2 -> stopRepeat()
                    3 -> toggleEmoji()
                    4 -> if (emojiTabDown >= 0) {
                        emojiCat = emojiTabDown
                        emojiScroll = 0f
                    }
                }
                emojiTouch = 0
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                stopRepeat()
                emojiTouch = 0
                invalidate()
            }
        }
        return true
    }

    // ───────────────────────── долгое нажатие ─────────────────────────

    private fun alternativesFor(k: Key): List<String> {
        if (k.kind != Kind.CHAR || numeric != Numeric.NONE) return emptyList()
        val result = ArrayList<String>()
        val letters = if (isRussian) ruRows else enRows
        val idx = if (symbols) -1 else letters[0].indexOf(k.label)
        if (idx in 0..9) result.add(((idx + 1) % 10).toString()) // цифры верхнего ряда
        extraAlts[k.label]?.let { result.addAll(it) }
        return if (!symbols && shift != ShiftState.OFF) result.map { it.uppercase() } else result
    }

    private fun showPopup() {
        val key = pendingKey ?: return
        val items = alternativesFor(key)
        if (items.isEmpty()) return

        popupKey = key
        popupItems = items
        popupPointer = pendingPointer
        popupItemW = key.rect.width()

        val total = popupItemW * items.size
        var left = key.rect.left
        if (left + total > width - pad) left = width - pad - total
        if (left < pad) left = pad

        val h = key.rect.height()
        var top = key.rect.top - h - pad
        if (top < 0f) top = key.rect.top // верхний ряд: меню поверх самого ряда
        popupRect.set(left, top, left + total, top + h)

        popupSel = ((pendingX - left) / popupItemW).toInt().coerceIn(0, items.size - 1)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        invalidate()
    }

    private fun updatePopupSelection(x: Float) {
        if (popupItems.isEmpty()) return
        val sel = ((x - popupRect.left) / popupItemW).toInt().coerceIn(0, popupItems.size - 1)
        if (sel != popupSel) {
            popupSel = sel
            invalidate()
        }
    }

    private fun closePopup() {
        if (popupKey == null) return
        popupKey = null
        popupPointer = -1
        popupItems = emptyList()
        invalidate()
    }

    private fun cancelKeyLongPress() {
        handler.removeCallbacks(longPressRunnable)
        pendingKey = null
        pendingPointer = -1
    }

    // ───────────────────────── касания (мультитач) ─────────────────────────

    private fun keyAt(x: Float, y: Float): Key? {
        if (rows.isEmpty() || height == 0 || y < barH) return null
        val rowHeight = (height - barH) / rows.size
        val r = ((y - barH) / rowHeight).toInt().coerceIn(0, rows.size - 1)
        var best: Key? = null
        var bestDist = Float.MAX_VALUE
        for (k in rows[r]) {
            if (k.kind == Kind.SPACER) continue
            val d = when {
                x < k.rect.left -> k.rect.left - x
                x > k.rect.right -> x - k.rect.right
                else -> 0f
            }
            if (d < bestDist) {
                bestDist = d
                best = k
            }
        }
        return best
    }

    private fun smartKeyAt(x: Float, y: Float): Key? {
        val plain = keyAt(x, y)
        if (plain == null || plain.kind != Kind.CHAR || symbols || numeric != Numeric.NONE) return plain
        if (!plain.label[0].isLetter()) return plain
        val weights = (context as? KeyboardService)?.nextLetterWeights(isRussian) ?: return plain
        val keys = rows.flatten().filter { it.kind == Kind.CHAR && it.label[0].isLetter() }
        val targets = keys.map {
            TouchModel.Target(it.label[0], it.rect.left, it.rect.top, it.rect.right, it.rect.bottom)
        }
        return keys.getOrNull(TouchModel.pick(x, y, targets, weights)) ?: plain
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked

        if (emojiMode) return onEmojiTouch(event)

        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = event.actionIndex
                // быстрый набор двумя пальцами: сначала печатаем уже нажатую букву
                for (heldId in active.filterValues { it.kind == Kind.CHAR || it.kind == Kind.SPACE }.keys.toList()) {
                    active.remove(heldId)?.let { onKeyUp(it, heldId) }
                }
                val key = smartKeyAt(event.getX(i), event.getY(i))
                if (key != null) {
                    val id = event.getPointerId(i)
                    active[id] = key
                    onKeyDown(key, id, event.getX(i))
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    if (active[event.getPointerId(i)]?.kind != Kind.SPACE) continue
                    val dx = event.getX(i) - spaceDownX
                    // первые 24dp прощаем: палец часто чуть съезжает при обычном пробеле
                    if (!spaceSwiped && abs(dx) < 24f * dp) continue
                    val steps = TextRules.cursorSteps(dx, 14f * dp)
                    if (steps != 0) {
                        spaceSwiped = true
                        spaceDownX += steps * 14f * dp
                        (context as? KeyboardService)?.moveCursor(steps)
                    }
                }
                if (popupKey != null) {
                    for (i in 0 until event.pointerCount) {
                        if (event.getPointerId(i) == popupPointer) {
                            updatePopupSelection(event.getX(i))
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val id = event.getPointerId(event.actionIndex)
                val key = active.remove(id)
                if (key != null) onKeyUp(key, id)
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                active.clear()
                stopRepeat()
                cancelKeyLongPress()
                closePopup()
                invalidate()
            }
        }
        return true
    }

    private fun onKeyDown(k: Key, id: Int, x: Float) {
        val service = context as? KeyboardService
        when (k.kind) {
            Kind.CHAR -> {
                // Буква печатается при отпускании (см. onKeyUp), чтобы работало долгое нажатие
                if (alternativesFor(k).isNotEmpty()) {
                    cancelKeyLongPress()
                    pendingKey = k
                    pendingPointer = id
                    pendingX = x
                    handler.postDelayed(longPressRunnable, LONG_PRESS_MS)
                }
            }
            Kind.SPACE -> {
                spaceDownX = x
                spaceSwiped = false
            }
            Kind.ENTER -> service?.onKeyPress(KEY_ENTER)
            Kind.DELETE -> {
                service?.onKeyPress(KEY_DELETE)
                startRepeat()
            }
            Kind.SHIFT -> toggleShift()
            Kind.LANG -> switchLanguage()
            Kind.MORE -> {
                symbolsPage = 1 - symbolsPage
                rebuild()
            }
            Kind.NUMPAD -> {
                numeric = Numeric.NUMBER
                symbols = false
                rebuild()
            }
            Kind.SYMBOLS -> {
                symbolsPage = 0
                symbols = true
                rebuild()
            }
            Kind.LETTERS -> {
                numeric = Numeric.NONE
                symbols = false
                rebuild()
            }
            Kind.SPACER -> {}
        }
    }

    private fun switchLanguage() {
        isRussian = !isRussian
        prefs().edit().putBoolean(PREF_LANG_RU, isRussian).apply()
        rebuild()
    }

    private fun onKeyUp(k: Key, id: Int) {
        val service = context as? KeyboardService
        if (id == pendingPointer) cancelKeyLongPress()

        if (k.kind == Kind.SPACE) {
            if (!spaceSwiped) service?.onKeyPress(KEY_SPACE)
            return
        }
        if (k.kind == Kind.DELETE) {
            stopRepeat()
            return
        }
        if (k.kind != Kind.CHAR) return

        // Отпустили палец над меню долгого нажатия: вставляем выбранный символ
        if (popupKey != null && id == popupPointer) {
            val text = popupItems.getOrNull(popupSel)
            closePopup()
            if (text != null) service?.onKeyPress(text.codePointAt(0))
            return
        }

        val upper = !symbols && shift != ShiftState.OFF
        val text = if (upper) k.label.uppercase() else k.label
        service?.onKeyPress(text.codePointAt(0))
    }

    // Один тап: Shift на одну букву. Двойной тап: Caps Lock. Ещё тап: выключить.
    private fun toggleShift() {
        val now = SystemClock.uptimeMillis()
        val doubleTap = now - lastShiftTap < 350
        lastShiftTap = now
        shift = when {
            shift == ShiftState.LOCK -> {
                lastShiftTap = 0L
                ShiftState.OFF
            }
            doubleTap -> ShiftState.LOCK
            shift == ShiftState.ONCE -> ShiftState.OFF
            else -> ShiftState.ONCE
        }
    }

    private fun startRepeat() {
        handler.removeCallbacks(repeatRunnable)
        handler.postDelayed(repeatRunnable, 400)
    }

    private fun stopRepeat() {
        handler.removeCallbacks(repeatRunnable)
    }

    override fun onDetachedFromWindow() {
        stopRepeat()
        cancelKeyLongPress()
        closePopup()
        active.clear()
        super.onDetachedFromWindow()
    }
}
