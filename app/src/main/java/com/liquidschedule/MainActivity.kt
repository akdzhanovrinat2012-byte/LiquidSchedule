package com.liquidschedule

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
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
import com.liquidschedule.graphics.LiquidBackdropDrawable
import com.liquidschedule.graphics.LiquidGlassPanel
import com.liquidschedule.graphics.LiquidGlassRenderer
import com.liquidschedule.notifications.DailyRoutineScheduler
import com.liquidschedule.notifications.LockScreenCard
import com.liquidschedule.notifications.ReminderScheduler
import com.liquidschedule.domain.ExtraClass
import com.liquidschedule.domain.Holiday
import com.liquidschedule.domain.RoutineItem
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var repository: ScheduleRepository
    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var pageHost: FrameLayout
    private lateinit var bottomNavPanel: LiquidGlassPanel
    private var rootView: LinearLayout? = null
    private var currentPageScroll: ScrollView? = null
    private var displayedPage: Page? = null
    private val pageScrollPositions = mutableMapOf<Page, Int>()
    private val navTabs = mutableMapOf<Page, LinearLayout>()
    private var page = Page.HOME
    private var selectedDay = DayOfWeek.MONDAY
    private var selectedCalendarDate = LocalDate.now()
    private val ru = Locale("ru")
    private val uiHandler = Handler(Looper.getMainLooper())
    private var lastRenderedDate = LocalDate.now()
    private var activeTheme = WidgetTheme.LIQUID_GLASS
    private var appliedBackdropTheme: WidgetTheme? = null
    private var activeAccent = 0xFF8DD7FF.toInt()
    private var liveTimeLabel: TextView? = null
    private var liveStatusLabel: TextView? = null
    private var liveLessonLabel: TextView? = null
    private var liveCountdownLabel: TextView? = null
    private var liveDayProgressLabel: TextView? = null
    private var liveLessonProgress: ProgressBar? = null
    private var liveDayProgress: ProgressBar? = null
    private val accent: Int get() = activeAccent
    private val previewTicker = object : Runnable {
        override fun run() {
            if (::repository.isInitialized) {
                if (LocalDate.now() != lastRenderedDate) render(animate = false)
                else if (page == Page.HOME) refreshLiveHome()
            }
            uiHandler.postDelayed(this, 60_000L)
        }
    }

    private enum class Page { HOME, EDITOR, CALENDAR, ROUTINE, APPEARANCE, SETTINGS }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = ScheduleRepository(this)
        applyThemeAccents(repository.theme())
        render(animate = false)
    }

    override fun onResume() {
        super.onResume()
        if (::repository.isInitialized) {
            if (LocalDate.now() != lastRenderedDate) render(animate = false) else refreshLiveHome()
            DailyRoutineScheduler.scheduleNext(this)
            LockScreenCard.schedule(this)
            LockScreenCard.show(this)
        }
        uiHandler.removeCallbacks(previewTicker)
        uiHandler.postDelayed(previewTicker, 60_000L)
    }

    override fun onPause() {
        uiHandler.removeCallbacks(previewTicker)
        super.onPause()
    }

    @Deprecated("Framework back callback remains compatible with the app's minimum SDK")
    override fun onBackPressed() {
        if (page != Page.HOME) {
            page = Page.HOME
            render()
        } else super.onBackPressed()
    }

    @Deprecated("Uses the framework runtime-permission callback for POST_NOTIFICATIONS")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 82 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            LockScreenCard.show(this)
            DailyRoutineScheduler.scheduleNext(this)
            ReminderScheduler.scheduleNext(this)
        }
    }

    private fun render(animate: Boolean = true) {
        lastRenderedDate = LocalDate.now()
        activeTheme = repository.theme()
        activeAccent = LiquidGlassRenderer.accentColor(activeTheme)
        liveTimeLabel = null; liveStatusLabel = null; liveLessonLabel = null; liveCountdownLabel = null
        liveDayProgressLabel = null; liveLessonProgress = null; liveDayProgress = null

        val firstRender = rootView == null
        val root = rootView ?: createRoot().also { rootView = it }
        if (appliedBackdropTheme != activeTheme) {
            root.background = LiquidBackdropDrawable(resources.displayMetrics.density, activeTheme)
            appliedBackdropTheme = activeTheme
        }
        bottomNavPanel.updateTheme(activeTheme)
        val previousPage = displayedPage
        val oldScroll = currentPageScroll
        if (oldScroll != null && previousPage != null) pageScrollPositions[previousPage] = oldScroll.scrollY

        // Drop any interrupted outgoing page first; keep just the currently displayed page for crossfade.
        val keep = oldScroll
        (0 until pageHost.childCount).map(pageHost::getChildAt).filter { it !== keep }.forEach { outgoing ->
            outgoing.animate().cancel()
            pageHost.removeView(outgoing)
        }

        scroll = ScrollView(this).apply { isFillViewport = false; clipToPadding = false; overScrollMode = View.OVER_SCROLL_NEVER }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(14)) }
        scroll.addView(content)
        when (page) {
            Page.HOME -> buildHome()
            Page.EDITOR -> buildEditor()
            Page.CALENDAR -> buildCalendar()
            Page.ROUTINE -> buildRoutine()
            Page.APPEARANCE -> buildAppearance()
            Page.SETTINGS -> buildSettings()
        }
        pageHost.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        val restoreY = if (previousPage == page) oldScroll?.scrollY ?: 0 else pageScrollPositions[page] ?: 0
        if (restoreY > 0) scroll.post { scroll.scrollTo(0, restoreY) }
        currentPageScroll = scroll
        displayedPage = page
        refreshNavigationSelection()

        val shouldAnimate = animate && oldScroll != null && repository.animationsEnabled()
        if (shouldAnimate) animatePageTransition(oldScroll, scroll, previousPage)
        else {
            oldScroll?.let { pageHost.removeView(it) }
            scroll.alpha = 1f
            scroll.translationX = 0f
        }
        if (firstRender) setContentView(root)
    }

    private fun createRoot(): LinearLayout {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = LiquidBackdropDrawable(resources.displayMetrics.density, activeTheme)
        }
        appliedBackdropTheme = activeTheme
        val shell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(4))
        }
        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(12))
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_liquid_schedule_mark)
            contentDescription = getString(R.string.app_logo_description)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        brandRow.addView(logo, LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(10) })
        val brand = TextView(this).apply {
            text = "LIQUID  /  SCHEDULE 2.3"
            textSize = 12f; letterSpacing = .16f; setTextColor(Color.rgb(132, 193, 233)); typeface = Typeface.DEFAULT_BOLD
        }
        brandRow.addView(brand)
        shell.addView(brandRow)
        pageHost = FrameLayout(this).apply { clipChildren = false; clipToPadding = false }
        shell.addView(pageHost, LinearLayout.LayoutParams(-1, 0, 1f))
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
        return root
    }

    private fun animatePageTransition(oldPage: ScrollView, newPage: ScrollView, previousPage: Page?) {
        val direction = if (previousPage == null || page.ordinal >= previousPage.ordinal) 1 else -1
        oldPage.isEnabled = false
        newPage.alpha = 0f
        newPage.translationX = dp(8 * direction).toFloat()
        val interpolator = android.view.animation.DecelerateInterpolator(1.5f)
        oldPage.animate().alpha(0f).translationX(dp(-5 * direction).toFloat())
            .setDuration(180L).setInterpolator(interpolator)
            .withEndAction { if (oldPage.parent === pageHost) pageHost.removeView(oldPage) }
            .start()
        newPage.animate().alpha(1f).translationX(0f)
            .setDuration(210L).setInterpolator(interpolator).start()
    }

    private fun refreshNavigationSelection() {
        navTabs.forEach { (target, tab) ->
            val selected = page == target || (target == Page.SETTINGS && page in setOf(Page.ROUTINE, Page.APPEARANCE))
            tab.background = rounded(if (selected) withAlpha(accent, 42) else Color.TRANSPARENT, 14,
                if (selected) withAlpha(accent, 120) else Color.TRANSPARENT)
            (tab.getChildAt(0) as? TextView)?.setTextColor(if (selected) accent else MUTED)
            (tab.getChildAt(1) as? TextView)?.apply {
                setTextColor(if (selected) WHITE else MUTED)
                typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
        }
    }

    private fun refreshLiveHome() {
        if (page != Page.HOME || liveTimeLabel == null) return
        val now = ZonedDateTime.now()
        val state = ScheduleEngine.calculate(now, repository.scheduleFor(now.toLocalDate()))
        liveTimeLabel?.text = now.format(DateTimeFormatter.ofPattern("HH:mm", ru))
        liveStatusLabel?.text = state.status
        liveLessonLabel?.text = state.lesson
        liveCountdownLabel?.text = state.countdown
        liveLessonProgress?.setProgress(state.lessonProgress, true)
        liveDayProgress?.setProgress(state.dayProgress, true)
        liveDayProgressLabel?.text = "${state.dayProgress}%"
    }

    private fun buildHome() {
        val now = ZonedDateTime.now()
        val plan = repository.scheduleFor(now.toLocalDate())
        val state = ScheduleEngine.calculate(now, plan)
        val date = now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", ru)).replaceFirstChar { it.titlecase(ru) }
        val hero = panel()
        addText(hero, "LIQUID SCHEDULE  ·  LIVE WIDGET PREVIEW", 9f, accent, true)
        liveTimeLabel = addText(hero, "${now.format(DateTimeFormatter.ofPattern("HH:mm", ru))}", 42f, WHITE, true, top = 5)
        addText(hero, date, 14f, MUTED)
        liveStatusLabel = addText(hero, state.status, 11f, accent, true, top = 20)
        liveLessonLabel = addText(hero, state.lesson, 22f, WHITE, true, top = 4)
        liveCountdownLabel = addText(hero, state.countdown, 13f, MUTED, top = 4)
        liveLessonProgress = progress(state.lessonProgress)
        hero.addView(liveLessonProgress, LinearLayout.LayoutParams(-1, dp(5)).apply { topMargin = dp(15) })
        val dayProgressRow = rowLabel(hero, "ПРОГРЕСС УЧЕБНОГО ДНЯ", "${state.dayProgress}%", top = 12)
        liveDayProgressLabel = dayProgressRow.getChildAt(1) as TextView
        liveDayProgress = progress(state.dayProgress)
        hero.addView(liveDayProgress, LinearLayout.LayoutParams(-1, dp(4)).apply { topMargin = dp(7) })
        content.addView(hero)

        sectionTitle("РАСПИСАНИЕ СЕГОДНЯ", if (plan.lessons.isEmpty()) "Нет уроков" else "${plan.lessons.size} уроков")
        if (plan.lessons.isEmpty()) {
            val empty = panel(); addText(empty, "На сегодня расписание свободно.", 15f, MUTED)
            content.addView(empty)
        } else plan.lessons.forEachIndexed { index, lesson ->
            val line = panel(padding = 14)
            val end = lesson.start.plusMinutes(lesson.durationMinutes.toLong())
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val time = TextView(this).apply { text = "${lesson.start}\n${end}"; textSize = 12f; setTextColor(accent); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER }
            row.addView(time, LinearLayout.LayoutParams(dp(58), -2))
            val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
            addText(info, lesson.subject.ifBlank { "Урок ${index + 1}" }, 15f, WHITE, true)
            val details = if (lesson.room.isBlank()) "Перемена ${lesson.breakMinutes} мин" else "Кабинет ${lesson.room} · ${lesson.breakMinutes} мин"
            addText(info, details, 11f, MUTED, top = 3)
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

    private fun buildCalendar() {
        pageHeading("Календарь", "Личные даты, дополнительные занятия и счётчик до каникул.")
        val holidayCard = panel()
        addText(holidayCard, "ДО КАНИКУЛ", 10f, accent, true)
        val holiday = repository.holiday()
        if (holiday == null) {
            addText(holidayCard, "Дата каникул не задана", 17f, WHITE, true, top = 7)
            addText(holidayCard, "Выберите число, месяц и год — приложение будет считать дни до этой даты.", 12f, MUTED, top = 4)
        } else {
            val remaining = ChronoUnit.DAYS.between(LocalDate.now(), holiday.date)
            val dateText = holiday.date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", ru))
            addText(holidayCard, holiday.name, 18f, WHITE, true, top = 7)
            addText(holidayCard, dateText, 13f, MUTED, top = 3)
            addText(holidayCard, when {
                remaining > 0 -> "$remaining ${dayWord(remaining)} осталось"
                remaining == 0L -> "Каникулы начинаются сегодня"
                else -> "Дата прошла — выберите следующий период"
            }, 16f, accent, true, top = 8)
        }
        holidayCard.addView(pillButton(if (holiday == null) "ЗАДАТЬ ДАТУ КАНИКУЛ" else "ИЗМЕНИТЬ ДАТУ") {
            showDatePicker(holiday?.date ?: LocalDate.now()) { picked ->
                repository.setHoliday(Holiday("Каникулы", picked)); render()
            }
        }, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(12) })
        if (holiday != null) holidayCard.addView(pillButton("УДАЛИТЬ ДАТУ", subtle = true) {
            repository.setHoliday(null); render()
        }, LinearLayout.LayoutParams(-1, dp(40)).apply { topMargin = dp(6) })
        content.addView(holidayCard)

        val agenda = panel()
        addText(agenda, "ДАТА И РАСПИСАНИЕ", 10f, accent, true)
        val dateTitle = selectedCalendarDate.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", ru))
            .replaceFirstChar { it.titlecase(ru) }
        addText(agenda, dateTitle, 17f, WHITE, true, top = 6)
        agenda.addView(pillButton("ВЫБРАТЬ ДАТУ") {
            showDatePicker(selectedCalendarDate) { selectedCalendarDate = it; render() }
        }, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(10) })
        val weekly = repository.load()[selectedCalendarDate.dayOfWeek].lessons
        val extras = repository.extraClasses().filter { it.date == selectedCalendarDate }
        sectionInCard(agenda, "Обычные занятия")
        if (weekly.isEmpty()) addText(agenda, "Нет обычных уроков на этот день.", 12f, MUTED)
        weekly.forEach { addAgendaLesson(agenda, it, null) }
        sectionInCard(agenda, "Дополнительные занятия")
        if (extras.isEmpty()) addText(agenda, "Дополнительных занятий нет.", 12f, MUTED)
        extras.forEach { extra ->
            addAgendaLesson(agenda, extra.lesson, extra.id) {
                repository.removeExtraClass(extra.id)
                changed()
            }
        }
        agenda.addView(pillButton("＋  ДОБАВИТЬ ДОПОЛНИТЕЛЬНОЕ ЗАНЯТИЕ") { addExtraClass() },
            LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(12) })
        content.addView(agenda)
    }

    private fun addAgendaLesson(parent: LinearLayout, lesson: Lesson, extraId: String?, onRemove: (() -> Unit)? = null) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(5), 0, dp(5)) }
        val text = TextView(this).apply {
            val end = lesson.start.plusMinutes(lesson.durationMinutes.toLong())
            this.text = "${lesson.start}–$end  ·  ${lesson.subject}" + if (lesson.room.isBlank()) "" else " · ${lesson.room}"
            textSize = 12f; setTextColor(WHITE)
        }
        row.addView(text, LinearLayout.LayoutParams(0, -2, 1f))
        if (extraId != null) onRemove?.let { remove ->
            row.addView(pillButton("УДАЛИТЬ", subtle = true, action = remove), LinearLayout.LayoutParams(-2, dp(34)))
        }
        parent.addView(row)
    }

    private fun sectionInCard(parent: LinearLayout, title: String) {
        addText(parent, title.uppercase(ru), 9f, accent, true, top = 12)
    }

    private fun addExtraClass() {
        showDatePicker(selectedCalendarDate) { date ->
            TimePickerDialog(this, { _, hour, minute ->
                val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(8), dp(22), 0) }
                val subject = field("Название занятия", "Дополнительное занятие")
                val room = field("Кабинет (необязательно)", "")
                val length = field("Длительность, минут", "60", InputType.TYPE_CLASS_NUMBER)
                listOf(subject, room, length).forEach(form::addView)
                AlertDialog.Builder(this).setTitle(date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", ru)))
                    .setView(form).setNegativeButton("Отмена", null)
                    .setPositiveButton("Добавить") { _, _ ->
                        val duration = length.text.toString().toIntOrNull()?.coerceIn(1, 240) ?: 60
                        repository.addExtraClass(ExtraClass(date = date, lesson = Lesson(
                            subject.text.toString().trim().ifBlank { "Дополнительное занятие" }, LocalTime.of(hour, minute), duration, 0, room.text.toString().trim()
                        )))
                        selectedCalendarDate = date
                        changed()
                    }.show()
            }, 15, 30, true).show()
        }
    }

    private fun showDatePicker(initial: LocalDate, onSelected: (LocalDate) -> Unit) {
        android.app.DatePickerDialog(this, { _, year, month, day -> onSelected(LocalDate.of(year, month + 1, day)) },
            initial.year, initial.monthValue - 1, initial.dayOfMonth).show()
    }

    private fun dayWord(value: Long): String = when (value % 10) {
        1L -> if (value % 100L == 11L) "дней" else "день"
        2L, 3L, 4L -> if (value % 100L in 12L..14L) "дней" else "дня"
        else -> "дней"
    }

    private fun buildRoutine() {
        pageHeading("Распорядок дня", "Добавляйте обычные дела и приёмы пищи. Для каждого пункта можно включить локальное уведомление.")
        val items = repository.routineItems()
        if (items.isEmpty()) {
            val empty = panel(); addText(empty, "Пока нет пунктов распорядка.", 15f, WHITE, true)
            addText(empty, "Добавьте время еды или напоминание о ежедневном деле.", 12f, MUTED, top = 5)
            content.addView(empty)
        }
        items.forEach { item ->
            val card = panel(padding = 14)
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            addText(labels, item.title, 15f, WHITE, true)
            addText(labels, "${item.time}  ·  ${if (item.isMeal) "ПРИЁМ ПИЩИ" else "РАСПОРЯДОК"}", 10f, accent, top = 4)
            row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
            val reminder = Switch(this).apply { isChecked = item.reminderEnabled; text = ""; tintSwitch(this) }
            reminder.setOnCheckedChangeListener { _, enabled -> updateRoutineReminder(item, enabled) }
            row.addView(reminder)
            card.addView(row)
            val actions = horizontalRow()
            actions.addView(pillButton("ИЗМЕНИТЬ") { editRoutineItem(item) }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(6) })
            actions.addView(pillButton("УДАЛИТЬ", subtle = true) { deleteRoutineItem(item) }, LinearLayout.LayoutParams(0, dp(38), 1f))
            card.addView(actions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(9) })
            content.addView(card)
        }
        content.addView(pillButton("＋  ДОБАВИТЬ ДЕЛО") { editRoutineItem(null, false) },
            LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(4) })
        content.addView(pillButton("＋  ДОБАВИТЬ ПРИЁМ ПИЩИ") { editRoutineItem(null, true) },
            LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(7) })
        addText(content, "Android может задержать уведомление в энергосберегающем режиме. Разрешите уведомления Liquid Schedule в настройках телефона.", 11f, MUTED, top = 12)
    }

    private fun editRoutineItem(existing: RoutineItem?, meal: Boolean = existing?.isMeal ?: false) {
        val initial = existing?.time ?: LocalTime.of(12, 0)
        android.app.TimePickerDialog(this, { _, hour, minute ->
            val titleField = field(if (meal) "Название приёма пищи" else "Название дела",
                existing?.title ?: if (meal) "Приём пищи" else "Новое дело")
            AlertDialog.Builder(this).setTitle(if (existing == null) "Добавить в распорядок" else "Изменить пункт")
                .setView(titleField).setNegativeButton("Отмена", null)
                .setPositiveButton("Сохранить") { _, _ ->
                    val updated = RoutineItem(
                        id = existing?.id ?: java.util.UUID.randomUUID().toString(),
                        title = titleField.text.toString().trim().ifBlank { if (meal) "Приём пищи" else "Дело" },
                        time = LocalTime.of(hour, minute), isMeal = meal,
                        reminderEnabled = existing?.reminderEnabled ?: true
                    )
                    val list = repository.routineItems().filterNot { it.id == updated.id } + updated
                    repository.saveRoutineItems(list)
                    DailyRoutineScheduler.scheduleNext(this)
                    if (updated.reminderEnabled) requestNotificationPermissionIfNeeded()
                    changed()
                }.show()
        }, initial.hour, initial.minute, true).show()
    }

    private fun updateRoutineReminder(item: RoutineItem, enabled: Boolean) {
        repository.saveRoutineItems(repository.routineItems().map { if (it.id == item.id) it.copy(reminderEnabled = enabled) else it })
        if (enabled) requestNotificationPermissionIfNeeded()
        DailyRoutineScheduler.scheduleNext(this)
        Toast.makeText(this, if (enabled) "Напоминание включено" else "Напоминание выключено", Toast.LENGTH_SHORT).show()
    }

    private fun deleteRoutineItem(item: RoutineItem) {
        repository.saveRoutineItems(repository.routineItems().filterNot { it.id == item.id })
        DailyRoutineScheduler.scheduleNext(this)
        render()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 82)
        }
    }

    private fun buildAppearance() {
        pageHeading("Внешний вид", "Шесть тщательно подобранных палитр. Выбор сразу меняет стекло, акценты и виджет.")
        val current = activeTheme
        listOf(
            WidgetTheme.LIQUID_GLASS to ("Liquid Glass" to "Ледяной блик, глубина и светящаяся кромка"),
            WidgetTheme.MIDNIGHT to ("Midnight" to "Мягкие стальные отблески в тёмной ночной палитре"),
            WidgetTheme.NEON to ("Neon" to "Электрический сине-фиолетовый свет"),
            WidgetTheme.AURORA to ("Aurora" to "Северное сияние: глубокая бирюза и мягкая мята"),
            WidgetTheme.ROSE_QUARTZ to ("Rose Quartz" to "Дымчатый аметист с розовым перламутровым бликом"),
            WidgetTheme.ARCTIC to ("Arctic" to "Холодный серебристый лёд с акцентом на циан")
        ).forEach { (theme, copy) ->
            val card = panel(); val selected = theme == current
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val dot = TextView(this).apply { text = if (selected) "●" else "○"; textSize = 21f; setTextColor(LiquidGlassRenderer.accentColor(theme)) }
            row.addView(dot, LinearLayout.LayoutParams(dp(34), -2))
            val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            addText(labels, copy.first, 17f, WHITE, true)
            addText(labels, copy.second, 12f, MUTED, top = 4)
            if (selected) addText(labels, "АКТИВНЫЙ СТИЛЬ", 9f, LiquidGlassRenderer.accentColor(theme), true, top = 6)
            row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f)); card.addView(row)
            val stripe = View(this).apply {
                background = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, themePreviewColors(theme)
                ).apply { cornerRadius = dp(4).toFloat() }
            }
            card.addView(stripe, LinearLayout.LayoutParams(-1, dp(5)).apply { topMargin = dp(12) })
            card.isClickable = true; card.isFocusable = true
            card.foreground = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x22FFFFFF), null, rounded(Color.WHITE, 22, Color.TRANSPARENT)
            )
            card.setOnClickListener {
                if (activeTheme != theme) {
                    repository.setTheme(theme)
                    applyThemeAccents(theme)
                    refreshWidgets()
                    render()
                }
            }
            content.addView(card)
        }
        val now = ZonedDateTime.now()
        val live = ScheduleEngine.calculate(now, repository.scheduleFor(now.toLocalDate()))
        val preview = panel(padding = 16)
        addText(preview, "LIQUID SCHEDULE  ·  ${now.format(DateTimeFormatter.ofPattern("HH:mm", ru))}", 10f, accent, true)
        addText(preview, "${live.status}  ·  ${live.lesson}", 16f, WHITE, true, top = 8)
        addText(preview, live.countdown, 12f, MUTED, top = 4)
        preview.addView(progress(live.lessonProgress), LinearLayout.LayoutParams(-1, dp(4)).apply { topMargin = dp(10) })
        addText(preview, "Тема применена к виджету. Добавьте его через меню «Виджеты» на главном экране; доступные размеры зависят от лаунчера.", 11f, MUTED, top = 10)
        content.addView(preview)
    }

    private fun buildSettings() {
        pageHeading("Настройки", "Стиль, уведомления и распорядок на каждый день.")
        content.addView(pillButton("ЖИДКОЕ СТЕКЛО И ТЕМЫ") { page = Page.APPEARANCE; render() },
            LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(8) })
        content.addView(pillButton("РАСПОРЯДОК И ПРИЁМЫ ПИЩИ") { page = Page.ROUTINE; render() },
            LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(8) })

        val motion = panel()
        addSettingToggle(motion, "Плавные анимации", "Переходы между разделами и мягкое появление карточек", repository.animationsEnabled()) { enabled ->
            repository.setAnimationsEnabled(enabled)
            Toast.makeText(this, if (enabled) "Анимации включены" else "Анимации выключены", Toast.LENGTH_SHORT).show()
        }
        content.addView(motion)

        val school = panel()
        addSettingToggle(school, "Напоминание о занятиях", "За 5 минут до первого урока", repository.notificationsEnabled()) { enabled ->
            repository.setNotificationsEnabled(enabled)
            if (enabled) requestNotificationPermissionIfNeeded()
            ReminderScheduler.scheduleNext(this)
        }
        content.addView(school)

        val lock = panel()
        addSettingToggle(lock, "Карточка на экране блокировки", "Системное уведомление с текущим уроком; это не AppWidget", repository.lockCardEnabled()) { enabled ->
            if (enabled) requestNotificationPermissionIfNeeded()
            LockScreenCard.setEnabled(this, enabled)
        }
        addText(lock, "Android не предоставляет общего API сторонним приложениям для установки AppWidget на lock screen. Эта опция использует поддерживаемое системное уведомление; показывать его на экране блокировки должны разрешать настройки уведомлений телефона. Вид оболочки и приватность контролирует ОС.", 11f, MUTED, top = 9)
        lock.addView(pillButton("ОТКРЫТЬ НАСТРОЙКИ УВЕДОМЛЕНИЙ") {
            runCatching {
                startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName))
            }.onFailure { Toast.makeText(this, "Откройте настройки уведомлений Liquid Schedule вручную.", Toast.LENGTH_SHORT).show() }
        }, LinearLayout.LayoutParams(-1, dp(40)).apply { topMargin = dp(10) })
        content.addView(lock)

        val about = panel()
        addText(about, "LIQUID SCHEDULE 2.3", 17f, WHITE, true)
        addText(about, "Нативное приложение и интерактивный виджет · все расписания хранятся локально.", 12f, accent, top = 5)
        addText(about, "На виджете используется предварительно отрисованная shader-поверхность с криволинейными бликами, градиентами и двойной кромкой. Android RemoteViews не позволяет приложению сэмплировать обои или произвольно искажать фон под виджетом, поэтому аппаратно-зависимая рефракция ограничена возможностями лаунчера.", 11f, MUTED, top = 9)
        addText(about, "OriginOS и Samsung One UI могут показывать системные уведомления и/или предлагать собственные lock-screen механизмы. Универсальная установка стороннего виджета на экран блокировки не гарантируется.", 11f, MUTED, top = 8)
        content.addView(about)
    }

    private fun addSettingToggle(parent: LinearLayout, title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        addText(labels, title, 15f, WHITE, true)
        addText(labels, subtitle, 11f, MUTED, top = 4)
        row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
        val toggle = Switch(this).apply { isChecked = checked; tintSwitch(this) }
        toggle.setOnCheckedChangeListener { _, enabled -> onChange(enabled) }
        row.addView(toggle)
        parent.addView(row)
    }

    private fun tintSwitch(toggle: Switch) {
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf(-android.R.attr.state_checked))
        toggle.thumbTintList = android.content.res.ColorStateList(states, intArrayOf(accent, 0xFF9AA9B9.toInt()))
        toggle.trackTintList = android.content.res.ColorStateList(states, intArrayOf(withAlpha(accent, 136), 0x66788A9B))
    }

    private fun bottomNavigation(): LinearLayout {
        navTabs.clear()
        val nav = LiquidGlassPanel(this, resources.displayMetrics.density, activeTheme).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            setPadding(dp(9), dp(6), dp(9), dp(8))
        }
        bottomNavPanel = nav
        val destinations = listOf(
            Triple(Page.HOME, "⌂", "Главная"), Triple(Page.EDITOR, "◷", "Уроки"),
            Triple(Page.CALENDAR, "▦", "Календарь"), Triple(Page.SETTINGS, "⋯", "Ещё")
        )
        destinations.forEach { (target, icon, label) ->
            val selected = page == target || (target == Page.SETTINGS && page in setOf(Page.ROUTINE, Page.APPEARANCE))
            val tab = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(dp(4), dp(5), dp(4), dp(5))
                background = rounded(if (selected) withAlpha(accent, 42) else Color.TRANSPARENT, 14,
                    if (selected) withAlpha(accent, 120) else Color.TRANSPARENT)
                isClickable = true; isFocusable = true
                setOnClickListener { if (page != target) { page = target; render() } }
            }
            navTabs[target] = tab
            val glyph = TextView(this).apply {
                text = icon; textSize = 20f; gravity = Gravity.CENTER
                setTextColor(if (selected) accent else MUTED)
            }
            val caption = TextView(this).apply {
                text = label; textSize = 9f; gravity = Gravity.CENTER
                setTextColor(if (selected) WHITE else MUTED); typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
            tab.addView(glyph); tab.addView(caption)
            nav.addView(tab, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(3); marginEnd = dp(3) })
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
        val b = TextView(this).apply { text = detail; textSize = 11f; setTextColor(accent); gravity = Gravity.END }
        row.addView(a, LinearLayout.LayoutParams(0, -2, 1f)); row.addView(b); content.addView(row)
    }

    private fun panel(padding: Int = 18): LinearLayout = LiquidGlassPanel(this, resources.displayMetrics.density, activeTheme).apply {
        setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
        val params = LinearLayout.LayoutParams(-1, -2); params.bottomMargin = dp(10); layoutParams = params
    }

    private fun addText(parent: LinearLayout, text: String, size: Float, color: Int, bold: Boolean = false, top: Int = 0): TextView {
        val view = TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = true; setLineSpacing(dp(2).toFloat(), 1f)
        }
        parent.addView(view, LinearLayout.LayoutParams(-1, -2).apply { if (top > 0) topMargin = dp(top) })
        return view
    }

    private fun rowLabel(parent: LinearLayout, label: String, value: String, top: Int = 0): LinearLayout {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(top), 0, 0) }
        val a = TextView(this).apply { text = label; textSize = 9f; letterSpacing = .08f; setTextColor(MUTED) }
        val b = TextView(this).apply { text = value; textSize = 10f; setTextColor(accent); gravity = Gravity.END }
        row.addView(a, LinearLayout.LayoutParams(0, -2, 1f)); row.addView(b)
        parent.addView(row)
        return row
    }

    private fun progress(value: Int) = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100; progress = value; progressTintList = android.content.res.ColorStateList.valueOf(accent)
        progressBackgroundTintList = android.content.res.ColorStateList.valueOf(withAlpha(accent, 46))
    }

    private fun pillButton(text: String, selected: Boolean = false, subtle: Boolean = false, action: () -> Unit): TextView = TextView(this).apply {
        this.text = text; textSize = if (text.length > 22) 10f else 11f; gravity = Gravity.CENTER
        setTextColor(if (selected || !subtle) if (selected) WHITE else accent else MUTED)
        typeface = Typeface.DEFAULT_BOLD; setPadding(dp(12), dp(8), dp(12), dp(8))
        val shape = rounded(if (selected) withAlpha(accent, 116) else controlSurfaceColor(), 16,
            if (selected) withAlpha(accent, 220) else withAlpha(accent, 76))
        background = android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(withAlpha(accent, 58)), shape,
            rounded(Color.WHITE, 16, Color.TRANSPARENT)
        )
        isClickable = true; isFocusable = true
        setOnTouchListener { view, event ->
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> view.animate().scaleX(.985f).scaleY(.985f).setDuration(70L).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                    view.animate().scaleX(1f).scaleY(1f).setDuration(110L).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
            }
            false
        }
        setOnClickListener { action() }
    }

    private fun themePreviewColors(theme: WidgetTheme): IntArray = when (theme) {
        WidgetTheme.LIQUID_GLASS -> intArrayOf(0xFF123047.toInt(), 0xFF3D9BD4.toInt(), 0xFFD5F5FF.toInt())
        WidgetTheme.MIDNIGHT -> intArrayOf(0xFF0C1728.toInt(), 0xFF314969.toInt(), 0xFFB6D1F1.toInt())
        WidgetTheme.NEON -> intArrayOf(0xFF171630.toInt(), 0xFF734BD1.toInt(), 0xFF61DBFF.toInt())
        WidgetTheme.AURORA -> intArrayOf(0xFF102D32.toInt(), 0xFF247A70.toInt(), 0xFF99F1CF.toInt())
        WidgetTheme.ROSE_QUARTZ -> intArrayOf(0xFF2A1B31.toInt(), 0xFF875276.toInt(), 0xFFFFC0D8.toInt())
        WidgetTheme.ARCTIC -> intArrayOf(0xFF142630.toInt(), 0xFF477D91.toInt(), 0xFFC4F6FF.toInt())
    }

    private fun horizontalRow() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    private fun field(hint: String, value: String, inputType: Int = InputType.TYPE_CLASS_TEXT): EditText = EditText(this).apply {
        this.hint = hint; setText(value); setTextColor(WHITE); setHintTextColor(MUTED); textSize = 15f
        this.inputType = inputType; setSingleLine(true)
    }

    private fun withDay(schedule: Schedule, day: DayOfWeek, lessons: List<Lesson>): Schedule =
        Schedule(schedule.days.toMutableMap().apply { put(day, DaySchedule(lessons.sortedBy { it.start })) })

    private fun changed() {
        refreshWidgets(); ReminderScheduler.scheduleNext(this); DailyRoutineScheduler.scheduleNext(this); LockScreenCard.show(this); render()
        Toast.makeText(this, "Сохранено", Toast.LENGTH_SHORT).show()
    }

    private fun refreshWidgets() {
        sendBroadcast(Intent(this, ScheduleWidgetProvider::class.java).setAction("com.liquidschedule.ACTION_REFRESH"))
    }

    private fun applyThemeAccents(theme: WidgetTheme) {
        val overlay = when (theme) {
            WidgetTheme.LIQUID_GLASS -> R.style.ThemeAccentGlass
            WidgetTheme.MIDNIGHT -> R.style.ThemeAccentMidnight
            WidgetTheme.NEON -> R.style.ThemeAccentNeon
            WidgetTheme.AURORA -> R.style.ThemeAccentAurora
            WidgetTheme.ROSE_QUARTZ -> R.style.ThemeAccentRoseQuartz
            WidgetTheme.ARCTIC -> R.style.ThemeAccentArctic
        }
        this.theme.applyStyle(overlay, true)
        val systemBar = when (theme) {
            WidgetTheme.LIQUID_GLASS -> 0xFF080F1A.toInt()
            WidgetTheme.MIDNIGHT -> 0xFF080D18.toInt()
            WidgetTheme.NEON -> 0xFF0B0A1B.toInt()
            WidgetTheme.AURORA -> 0xFF051318.toInt()
            WidgetTheme.ROSE_QUARTZ -> 0xFF130B19.toInt()
            WidgetTheme.ARCTIC -> 0xFF071119.toInt()
        }
        window.statusBarColor = systemBar
        window.navigationBarColor = systemBar
    }

    private fun controlSurfaceColor(): Int = when (activeTheme) {
        WidgetTheme.LIQUID_GLASS -> 0xFF10283A.toInt()
        WidgetTheme.MIDNIGHT -> 0xFF121E30.toInt()
        WidgetTheme.NEON -> 0xFF1A1631.toInt()
        WidgetTheme.AURORA -> 0xFF102824.toInt()
        WidgetTheme.ROSE_QUARTZ -> 0xFF281A2D.toInt()
        WidgetTheme.ARCTIC -> 0xFF10222D.toInt()
    }

    private fun withAlpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun rounded(fill: Int, radius: Int, stroke: Int) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(radius).toFloat(); setStroke(dp(1), stroke)
    }

    companion object {
        private val WHITE = Color.rgb(237, 246, 255)
        private val MUTED = Color.rgb(157, 178, 202)
    }
}
