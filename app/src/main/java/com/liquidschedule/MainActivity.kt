package com.liquidschedule

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import com.liquidschedule.data.ScheduleRepository
import com.liquidschedule.domain.DaySchedule
import com.liquidschedule.domain.Lesson
import com.liquidschedule.domain.Schedule
import com.liquidschedule.domain.ScheduleEngine
import com.liquidschedule.domain.WidgetTheme
import com.liquidschedule.notifications.ReminderScheduler
import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var repository: ScheduleRepository
    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView
    private var page = Page.HOME
    private var selectedDay = DayOfWeek.MONDAY
    private val ru = Locale("ru")
    private val uiHandler = Handler(Looper.getMainLooper())
    private val previewTicker = object : Runnable {
        override fun run() {
            if (page == Page.HOME) render()
            uiHandler.postDelayed(this, 30_000L)
        }
    }

    private enum class Page { HOME, EDITOR, APPEARANCE, SETTINGS }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = ScheduleRepository(this)
        render()
    }

    override fun onResume() {
        super.onResume()
        if (::repository.isInitialized) render()
        uiHandler.removeCallbacks(previewTicker)
        uiHandler.postDelayed(previewTicker, 30_000L)
    }

    override fun onPause() {
        uiHandler.removeCallbacks(previewTicker)
        super.onPause()
    }

    private fun render() {
        val previousScrollY = if (::scroll.isInitialized) scroll.scrollY else 0
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(7, 13, 23))
        }
        val shell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(8)) }
        val brand = TextView(this).apply {
            text = "LIQUID  /  SCHEDULE 2.0"
            textSize = 12f; letterSpacing = .16f; setTextColor(Color.rgb(132, 193, 233)); typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(4), 0, dp(16))
        }
        shell.addView(brand)
        scroll = ScrollView(this).apply { isFillViewport = false; clipToPadding = false }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(14)) }
        scroll.addView(content)
        shell.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(shell, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(bottomNavigation(), LinearLayout.LayoutParams(-1, -2))
        root.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
                view.setPadding(0, bars.top, 0, bars.bottom)
            } else {
                view.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
            }
            insets
        }
        setContentView(root)
        when (page) {
            Page.HOME -> buildHome()
            Page.EDITOR -> buildEditor()
            Page.APPEARANCE -> buildAppearance()
            Page.SETTINGS -> buildSettings()
        }
        if (page == Page.HOME && previousScrollY > 0) scroll.post { scroll.scrollTo(0, previousScrollY) }
    }

    private fun buildHome() {
        val now = ZonedDateTime.now()
        val plan = repository.load()[now.dayOfWeek]
        val state = ScheduleEngine.calculate(now, plan)
        val date = now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", ru)).replaceFirstChar { it.titlecase(ru) }
        val hero = panel()
        addText(hero, "LIQUID SCHEDULE  ·  LIVE WIDGET PREVIEW", 9f, BLUE, true)
        addText(hero, "${now.format(DateTimeFormatter.ofPattern("HH:mm", ru))}", 42f, WHITE, true, top = 5)
        addText(hero, date, 14f, MUTED)
        addText(hero, state.status, 11f, BLUE, true, top = 20)
        addText(hero, state.lesson, 22f, WHITE, true, top = 4)
        addText(hero, state.countdown, 13f, MUTED, top = 4)
        hero.addView(progress(state.lessonProgress), LinearLayout.LayoutParams(-1, dp(5)).apply { topMargin = dp(15) })
        rowLabel(hero, "ПРОГРЕСС УЧЕБНОГО ДНЯ", "${state.dayProgress}%", top = 12)
        hero.addView(progress(state.dayProgress), LinearLayout.LayoutParams(-1, dp(4)).apply { topMargin = dp(7) })
        content.addView(hero)

        sectionTitle("РАСПИСАНИЕ СЕГОДНЯ", if (plan.lessons.isEmpty()) "Нет уроков" else "${plan.lessons.size} уроков")
        if (plan.lessons.isEmpty()) {
            val empty = panel(); addText(empty, "На сегодня расписание свободно.", 15f, MUTED)
            content.addView(empty)
        } else plan.lessons.forEachIndexed { index, lesson ->
            val line = panel(padding = 14)
            val end = lesson.start.plusMinutes(lesson.durationMinutes.toLong())
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val time = TextView(this).apply { text = "${lesson.start}\n${end}"; textSize = 12f; setTextColor(BLUE); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER }
            row.addView(time, LinearLayout.LayoutParams(dp(58), -2))
            val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
            addText(info, lesson.subject.ifBlank { "Урок ${index + 1}" }, 15f, WHITE, true)
            addText(info, if (lesson.room.isBlank()) "Урок ${index + 1} · перемена ${lesson.breakMinutes} мин" else "Кабинет ${lesson.room} · ${lesson.breakMinutes} мин", 11f, MUTED, top = 3)
            row.addView(info, LinearLayout.LayoutParams(0, -2, 1f)); line.addView(row); content.addView(line)
        }
        val action = pillButton("ОТКРЫТЬ РЕДАКТОР РАСПИСАНИЯ") { page = Page.EDITOR; render() }
        content.addView(action, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(8) })
        addText(content, "Виджет обновляется автоматически. Нажмите на него, чтобы открыть приложение.", 12f, MUTED, top = 14)
    }

    private fun buildEditor() {
        pageHeading("Редактор расписания", "Настройте предметы, звонки, длительность и перемены отдельно для каждого дня.")
        val dayPicker = horizontalRow()
        val dayScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(dayPicker) }
        DayOfWeek.values().forEach { day ->
            val short = day.getDisplayName(java.time.format.TextStyle.SHORT, ru).replaceFirstChar { it.titlecase(ru) }.trimEnd('.')
            dayPicker.addView(pillButton(short, selected = selectedDay == day) { selectedDay = day; render() },
                LinearLayout.LayoutParams(-2, dp(40)).apply { marginEnd = dp(6) })
        }
        content.addView(dayScroll)
        val schedule = repository.load()
        val lessons = schedule[selectedDay].lessons
        val dayTitle = selectedDay.getDisplayName(java.time.format.TextStyle.FULL, ru).replaceFirstChar { it.titlecase(ru) }
        sectionTitle(dayTitle, if (lessons.isEmpty()) "Выходной" else "${lessons.size} уроков")
        if (lessons.isEmpty()) {
            val empty = panel(); addText(empty, "На этот день занятий нет.", 14f, MUTED)
            content.addView(empty)
        }
        lessons.forEachIndexed { index, lesson ->
            val item = panel(padding = 15)
            val title = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            addText(left, lesson.subject.ifBlank { "Урок ${index + 1}" }, 16f, WHITE, true)
            val end = lesson.start.plusMinutes(lesson.durationMinutes.toLong())
            val details = "${lesson.start} – $end   ·   ${lesson.durationMinutes} мин   ·   перемена ${lesson.breakMinutes} мин" + if (lesson.room.isBlank()) "" else "   ·   ${lesson.room}"
            addText(left, details, 11f, MUTED, top = 5)
            title.addView(left, LinearLayout.LayoutParams(0, -2, 1f))
            title.addView(pillButton("ИЗМЕНИТЬ") { editLesson(index, lesson) }, LinearLayout.LayoutParams(-2, dp(38)))
            item.addView(title); content.addView(item)
        }
        content.addView(pillButton("＋  ДОБАВИТЬ УРОК") { addLesson() }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
        content.addView(pillButton("ВОССТАНОВИТЬ РАСПИСАНИЕ ПО УМОЛЧАНИЮ", subtle = true) {
            AlertDialog.Builder(this).setTitle("Восстановить расписание?")
                .setMessage("Текущие изменения будут заменены исходным расписанием на шесть уроков.")
                .setNegativeButton("Отмена", null).setPositiveButton("Восстановить") { _, _ -> repository.restoreDefaults(); changed() }.show()
        }, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(10) })
        addText(content, "Изменения хранятся на устройстве и применяются к виджету автоматически.", 12f, MUTED, top = 14)
    }

    private fun editLesson(index: Int, current: Lesson) = lessonDialog("Изменить урок", current) { updated ->
        val schedule = repository.load(); val list = schedule[selectedDay].lessons.toMutableList()
        if (index in list.indices) {
            val previous = list[index]
            val shift = java.time.temporal.ChronoUnit.MINUTES.between(previous.start, updated.start) +
                (updated.durationMinutes - previous.durationMinutes) + (updated.breakMinutes - previous.breakMinutes)
            list[index] = updated
            for (next in index + 1 until list.size) list[next] = list[next].copy(start = list[next].start.plusMinutes(shift))
        }
        repository.save(withDay(schedule, selectedDay, list)); changed()
    }.also { dialog ->
        dialog.setButton(AlertDialog.BUTTON_NEUTRAL, "Удалить") { _, _ ->
            val schedule = repository.load(); val list = schedule[selectedDay].lessons.toMutableList()
            if (index in list.indices) list.removeAt(index)
            repository.save(withDay(schedule, selectedDay, list)); changed()
        }
        dialog.show()
    }

    private fun addLesson() {
        val current = repository.load()[selectedDay].lessons
        val start = current.lastOrNull()?.let { it.start.plusMinutes((it.durationMinutes + it.breakMinutes).toLong()) } ?: java.time.LocalTime.of(8, 30)
        val next = Lesson("Новый предмет", start, 40, 10)
        lessonDialog("Добавить урок", next) { lesson ->
            val schedule = repository.load(); repository.save(withDay(schedule, selectedDay, schedule[selectedDay].lessons + lesson)); changed()
        }.show()
    }

    private fun lessonDialog(title: String, original: Lesson, save: (Lesson) -> Unit): AlertDialog {
        val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(8), dp(22), 0) }
        val subject = field("Предмет", original.subject)
        val room = field("Кабинет", original.room)
        val start = field("Начало (ЧЧ:ММ)", original.start.toString(), InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_NORMAL)
        val duration = field("Длительность, минут", original.durationMinutes.toString(), InputType.TYPE_CLASS_NUMBER)
        val pause = field("Перемена после урока, минут", original.breakMinutes.toString(), InputType.TYPE_CLASS_NUMBER)
        listOf(subject, room, start, duration, pause).forEach(form::addView)
        val dialog = AlertDialog.Builder(this).setTitle(title).setView(form)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val parsed = runCatching {
                    val time = java.time.LocalTime.parse(start.text.toString().trim())
                    val mins = duration.text.toString().toInt().coerceIn(1, 240)
                    val breakMins = pause.text.toString().toInt().coerceIn(0, 180)
                    Lesson(subject.text.toString().trim().ifBlank { "Новый предмет" }, time, mins, breakMins, room.text.toString().trim())
                }.getOrNull()
                if (parsed == null) Toast.makeText(this, "Проверьте время и числа в полях.", Toast.LENGTH_SHORT).show()
                else { save(parsed); dialog.dismiss() }
            }
        }
        return dialog
    }

    private fun buildAppearance() {
        pageHeading("Внешний вид", "Три варианта оформления стеклянного виджета. Выбор сразу применяется на главный экран.")
        val current = repository.theme()
        listOf(
            WidgetTheme.LIQUID_GLASS to ("Liquid Glass" to "Холодные отражения, стеклянный блик и тонкая светящаяся кромка"),
            WidgetTheme.MIDNIGHT to ("Midnight" to "Глубокие ночные оттенки и спокойные контрастные подписи"),
            WidgetTheme.NEON to ("Neon" to "Неоновые голубые и фиолетовые световые акценты")
        ).forEach { (theme, copy) ->
            val card = panel(); val selected = theme == current
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val dot = TextView(this).apply { text = if (selected) "◉" else "○"; textSize = 22f; setTextColor(if (selected) BLUE else MUTED) }
            row.addView(dot, LinearLayout.LayoutParams(dp(34), -2))
            val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            addText(labels, copy.first, 17f, WHITE, true); addText(labels, copy.second, 12f, MUTED, top = 4)
            row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f)); card.addView(row)
            card.setOnClickListener { repository.setTheme(theme); refreshWidgets(); render() }
            content.addView(card)
        }
        val now = ZonedDateTime.now()
        val live = ScheduleEngine.calculate(now, repository.load()[now.dayOfWeek])
        val preview = panel(padding = 16)
        val background = when (current) {
            WidgetTheme.LIQUID_GLASS -> R.drawable.widget_glass_background
            WidgetTheme.MIDNIGHT -> R.drawable.widget_background_midnight
            WidgetTheme.NEON -> R.drawable.widget_background_neon
        }
        preview.background = getDrawable(background)
        addText(preview, "LIQUID SCHEDULE  ·  ${now.format(DateTimeFormatter.ofPattern("HH:mm", ru))}", 10f, BLUE, true)
        addText(preview, "${live.status}  ·  ${live.lesson}", 16f, WHITE, true, top = 8)
        addText(preview, live.countdown, 12f, MUTED, top = 4)
        preview.addView(progress(live.lessonProgress), LinearLayout.LayoutParams(-1, dp(4)).apply { topMargin = dp(10) })
        addText(preview, "Тема применена к виджету. Добавьте его через меню «Виджеты» на главном экране; доступные размеры зависят от лаунчера.", 11f, MUTED, top = 10)
        content.addView(preview)
    }

    private fun buildSettings() {
        pageHeading("Настройки", "Управляйте уведомлениями и сведениями о приложении.")
        val notif = panel()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        addText(labels, "Напоминание о занятиях", 16f, WHITE, true)
        addText(labels, "За 5 минут до первого урока", 12f, MUTED, top = 4)
        row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
        val toggle = Switch(this).apply { isChecked = repository.notificationsEnabled() }
        toggle.setOnCheckedChangeListener { _, enabled ->
            repository.setNotificationsEnabled(enabled)
            if (enabled && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 82)
            }
            ReminderScheduler.scheduleNext(this)
        }
        row.addView(toggle); notif.addView(row); content.addView(notif)
        val about = panel()
        addText(about, "LIQUID SCHEDULE 2.0", 17f, WHITE, true)
        addText(about, "Нативный Android-виджет расписания · версия 2.0", 12f, BLUE, top = 5)
        addText(about, "Все данные расписания хранятся локально. Виджет работает как стандартный Android AppWidget на домашнем экране.", 12f, MUTED, top = 10)
        addText(about, "Экран блокировки: универсального публичного API для стороннего lock-screen виджета нет. Поддержка OriginOS и One UI зависит от конкретной версии прошивки и доступных OEM-механизмов; приложение не заявляет и не подменяет такую совместимость.", 12f, MUTED, top = 10)
        content.addView(about)
    }

    private fun bottomNavigation(): LinearLayout {
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            setPadding(dp(8), dp(7), dp(8), dp(14)); background = rounded(Color.rgb(12, 22, 36), 20, 0x445A7895)
        }
        listOf(Page.HOME to "Главная", Page.EDITOR to "Расписание", Page.APPEARANCE to "Стиль", Page.SETTINGS to "Ещё").forEach { (target, label) ->
            val button = TextView(this).apply {
                text = label; textSize = 11f; gravity = Gravity.CENTER
                setTextColor(if (page == target) BLUE else MUTED); setPadding(dp(5), dp(9), dp(5), dp(9))
                setOnClickListener { page = target; render() }
            }
            nav.addView(button, LinearLayout.LayoutParams(0, -2, 1f))
        }
        return nav
    }

    private fun pageHeading(title: String, description: String) {
        addText(content, title, 28f, WHITE, true)
        addText(content, description, 13f, MUTED, top = 6)
        content.addView(View(this), LinearLayout.LayoutParams(1, dp(14)))
    }

    private fun sectionTitle(title: String, detail: String) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(2), dp(20), dp(2), dp(9)) }
        val a = TextView(this).apply { text = title.uppercase(ru); textSize = 11f; letterSpacing = .09f; setTextColor(MUTED); typeface = Typeface.DEFAULT_BOLD }
        val b = TextView(this).apply { text = detail; textSize = 11f; setTextColor(BLUE); gravity = Gravity.END }
        row.addView(a, LinearLayout.LayoutParams(0, -2, 1f)); row.addView(b); content.addView(row)
    }

    private fun panel(padding: Int = 18): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
        background = rounded(Color.rgb(16, 29, 46), 22, 0x66587691)
        val params = LinearLayout.LayoutParams(-1, -2); params.bottomMargin = dp(10); layoutParams = params
    }

    private fun addText(parent: LinearLayout, text: String, size: Float, color: Int, bold: Boolean = false, top: Int = 0) {
        val view = TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = true; setLineSpacing(dp(2).toFloat(), 1f)
        }
        parent.addView(view, LinearLayout.LayoutParams(-1, -2).apply { if (top > 0) topMargin = dp(top) })
    }

    private fun rowLabel(parent: LinearLayout, label: String, value: String, top: Int = 0) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(top), 0, 0) }
        val a = TextView(this).apply { text = label; textSize = 9f; letterSpacing = .08f; setTextColor(MUTED) }
        val b = TextView(this).apply { text = value; textSize = 10f; setTextColor(BLUE); gravity = Gravity.END }
        row.addView(a, LinearLayout.LayoutParams(0, -2, 1f)); row.addView(b)
        parent.addView(row)
    }

    private fun progress(value: Int) = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100; progress = value; progressTintList = android.content.res.ColorStateList.valueOf(BLUE)
        progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0xFF31465D.toInt())
    }

    private fun pillButton(text: String, selected: Boolean = false, subtle: Boolean = false, action: () -> Unit): TextView = TextView(this).apply {
        this.text = text; textSize = if (text.length > 22) 10f else 11f; gravity = Gravity.CENTER
        setTextColor(if (selected || !subtle) if (selected) WHITE else BLUE else MUTED)
        typeface = Typeface.DEFAULT_BOLD; setPadding(dp(12), dp(8), dp(12), dp(8))
        background = rounded(if (selected) 0xFF214666.toInt() else 0xFF101D2E.toInt(), 16, if (selected) 0x997ACBFF.toInt() else 0x554C6985)
        setOnClickListener { action() }
    }

    private fun horizontalRow() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    private fun field(hint: String, value: String, inputType: Int = InputType.TYPE_CLASS_TEXT): EditText = EditText(this).apply {
        this.hint = hint; setText(value); setTextColor(WHITE); setHintTextColor(MUTED); textSize = 15f
        this.inputType = inputType; setSingleLine(true)
    }

    private fun withDay(schedule: Schedule, day: DayOfWeek, lessons: List<Lesson>): Schedule =
        Schedule(schedule.days.toMutableMap().apply { put(day, DaySchedule(lessons.sortedBy { it.start })) })

    private fun changed() {
        refreshWidgets(); ReminderScheduler.scheduleNext(this); render()
        Toast.makeText(this, "Сохранено", Toast.LENGTH_SHORT).show()
    }

    private fun refreshWidgets() {
        sendBroadcast(Intent(this, ScheduleWidgetProvider::class.java).setAction("com.liquidschedule.ACTION_REFRESH"))
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun rounded(fill: Int, radius: Int, stroke: Int) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(radius).toFloat(); setStroke(dp(1), stroke)
    }

    companion object {
        private val WHITE = Color.rgb(237, 246, 255)
        private val MUTED = Color.rgb(157, 178, 202)
        private val BLUE = Color.rgb(115, 198, 255)
    }
}
