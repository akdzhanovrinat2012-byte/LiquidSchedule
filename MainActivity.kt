package com.liquidschedule

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
            setBackgroundColor(0xFF0B1422.toInt())
        }

        val title = TextView(this).apply {
            text = "LIQUID SCHEDULE"
            textSize = 25f
            setTextColor(0xFFEAF4FF.toInt())
            gravity = Gravity.CENTER
        }

        val info = TextView(this).apply {
            text = "Версия 0.1\\n\\nВиджет готов к добавлению на главный экран.\\n\\nЗажми пустое место на рабочем столе → Виджеты → Liquid Schedule → перетащи виджет на экран.\\n\\nПока используется 6 уроков в день. Названия уроков и количество добавим в следующей версии."
            textSize = 16f
            setTextColor(0xFFB8CBE0.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 0)
        }

        root.addView(title)
        root.addView(info)
        setContentView(root)
    }
}
