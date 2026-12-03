package app.tvdoctor.ui

import android.app.AlertDialog
import android.content.res.Configuration
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import app.tvdoctor.MainActivity
import app.tvdoctor.Screen

class RemoteScreen(private val a: MainActivity) : Screen {
    private val landscape = a.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    override val view: View = LinearLayout(a).apply {
        orientation = if (landscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        setPadding(a.dp(6), a.dp(4), a.dp(6), a.dp(4))

        section(if (landscape) 1f else 5f) {
            row {
                key("⏻", 26, "Питание", Kind.DANGER)
                key("Домой", 3)
                key("Вход", 178, "Источник сигнала")
            }
            row {
                key("Громк. +", 24, "Громче")
                key("▲", 19, "Вверх")
                key("Канал +", 166, "Следующий канал")
            }
            row {
                key("◀", 21, "Влево")
                key("OK", 23, kind = Kind.PRIMARY)
                key("▶", 22, "Вправо")
            }
            row {
                key("Громк. −", 25, "Тише")
                key("▼", 20, "Вниз")
                key("Канал −", 167, "Предыдущий канал")
            }
            row {
                key("Назад", 4)
                key("Без звука", 164)
                key("Меню", 82)
            }
        }

        section(if (landscape) 1f else 4f) {
            row {
                key("⏮", 88, "Предыдущий")
                key("⏪", 89, "Перемотка назад")
                key("⏯", 85, "Пуск или пауза")
                key("⏩", 90, "Перемотка вперёд")
                key("⏭", 87, "Следующий")
                key("⏹", 86, "Стоп")
            }
            row {
                key("Поиск", 84)
                key("Голос", 231, "Голосовой поиск")
                control("Текст", "Ввести текст на телевизоре") { showTextInput() }
            }
            row { for (digit in 1..5) key(digit.toString(), 7 + digit) }
            row { for (digit in listOf(6, 7, 8, 9, 0)) key(digit.toString(), 7 + digit) }
        }
    }

    private fun LinearLayout.section(weight: Float, block: LinearLayout.() -> Unit) {
        val panel = vertical(a, 3).apply { background = rounded(a, Pal.SURFACE, 16) }
        add(
            panel, w = if (landscape) 0 else MATCH, h = if (landscape) MATCH else 0,
            weight = weight, start = 2, end = 2, top = 2, bottom = 2,
        )
        panel.block()
    }

    private fun LinearLayout.row(block: LinearLayout.() -> Unit) {
        add(LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }, h = 0, weight = 1f).block()
    }

    private fun LinearLayout.key(label: String, code: Int, description: String = label, kind: Kind = Kind.NORMAL) {
        control(label, description, kind) { send("input keyevent $code") }
    }

    private fun LinearLayout.control(label: String, description: String, kind: Kind = Kind.NORMAL, action: () -> Unit) {
        val button = makeButton(a, label, kind, action).apply {
            contentDescription = description
            setSingleLine()
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(a.dp(2), 0, a.dp(2), 0)
            setAutoSizeTextTypeUniformWithConfiguration(9, 18, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }
        add(button, w = 0, h = MATCH, weight = 1f, start = 2, end = 2, top = 2, bottom = 2)
    }

    private fun showTextInput() {
        val panel = vertical(a, 12)
        val field = panel.input("Текст для телевизора")
        panel.hbox(top = 6) {
            key("Стереть на ТВ", 67)
            key("Enter", 66)
        }.layoutParams = LinearLayout.LayoutParams(MATCH, a.dp(48)).apply { topMargin = a.dp(6) }
        val dialog = AlertDialog.Builder(a).setTitle("Ввод текста на ТВ").setView(panel)
            .setPositiveButton("Отправить", null).setNegativeButton("Закрыть", null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val text = field.text.toString()
            if (text.isEmpty()) {
                field.error = "Введите текст"
                return@setOnClickListener
            }
            val safe = text.replace("'", "'\\''").replace(" ", "%s")
            send("input text '$safe'")
            dialog.dismiss()
        }
    }

    private fun send(command: String) {
        if (!a.adb.isConnected) {
            a.toast("Сначала подключитесь к телевизору")
            return
        }
        a.work(null, { a.adb.run(command) }) { result ->
            if (result.looksFailed) a.toast("ТВ не принял команду: ${result.all.lineSequence().firstOrNull { it.isNotBlank() } ?: "ошибка"}")
        }
    }
}
