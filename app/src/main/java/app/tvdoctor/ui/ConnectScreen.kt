package app.tvdoctor.ui

import android.app.AlertDialog
import android.text.InputFilter
import android.text.InputType
import android.widget.EditText
import android.widget.ScrollView
import android.widget.LinearLayout
import app.tvdoctor.MainActivity
import app.tvdoctor.Screen
import app.tvdoctor.adb.NetScanner
import dadb.AdbAuthException
import dadb.AdbConnectException

class ConnectScreen(private val a: MainActivity) : Screen {
    private val page = Page(a)
    override val view get() = page.root
    private lateinit var found: LinearLayout

    override fun onShow(): Unit = page.reset {
        h1("TV Doctor")
        sub("Оптимизация Android TV и ТВ-приставок по Wi‑Fi: лишние приложения, реклама, тормоза, слежка.")

        card {
            h2("Подключение по коду")
            sub("На ТВ включите «Для разработчиков → Беспроводная отладка». Телефон и телевизор должны быть в одной сети.")
            val host = input("IP телевизора", a.prefs.getString("wirelessHost", a.prefs.getString("host", "")) ?: "",
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
            val port = input("Порт подключения", a.prefs.getString("wirelessPort", "") ?: "", InputType.TYPE_CLASS_NUMBER)
            sub("Порт подключения указан на главном экране «Беспроводная отладка» рядом с IP. Порт в окне с кодом обычно другой.")
            button("Запросить сопряжение по коду", Kind.PRIMARY) {
                pairingDialog(host)
            }
            button("Подключиться после сопряжения") {
                connect(host.text.toString(), port.text.toString(), wireless = true)
            }
        }

        card {
            h2("ADB по сети · порт 5555")
            sub(
                "• Настройки → Об устройстве (Система → Об устройстве) → 7 раз нажмите «Сборка», чтобы включить режим разработчика.\n" +
                    "• Настройки → Для разработчиков → включите «Отладка по USB» (и «Отладка по сети», если такой пункт есть).\n" +
                    "• Узнайте IP телевизора: Настройки → Сеть → ваша Wi‑Fi сеть.\n" +
                    "• Телефон и телевизор должны быть в одной сети.",
                top = 6,
            )
        }

        card {
            h2("Прямое подключение")
            val ip = input("IP телевизора, например 192.168.1.50", a.prefs.getString("host", "") ?: "",
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, top = 10)
            val port = input("Порт", a.prefs.getInt("port", 5555).toString(), InputType.TYPE_CLASS_NUMBER)
            button("Подключиться", Kind.PRIMARY, top = 10) { connect(ip.text.toString(), port.text.toString()) }
            button("Найти телевизор в сети") { scan() }
            found = vbox(top = 4)
            val recent = (a.prefs.getString("recent", "") ?: "").split(',').filter { it.isNotBlank() }
            if (recent.isNotEmpty()) {
                sub("Недавние:", top = 10)
                hscroll(top = 4) {
                    recent.forEach { r -> button(r) { connect(r.substringBefore(':'), r.substringAfter(':', "5555")) } }
                }
            }
            sub("Если приложение запущено на самом телевизоре, укажите 127.0.0.1 (нужна включённая «Отладка по сети»).", top = 10)
        }

        card {
            h2("Подтвердите прямое подключение на ТВ")
            sub("На экране ТВ появится «Разрешить отладку?». Отметьте «Всегда разрешать с этого компьютера» и нажмите «ОК».", top = 6)
        }

        card {
            h2("Если не подключается")
            sub(
                "• Проверьте, что VPN на телефоне выключен.\n" +
                    "• Перезагрузите телевизор и повторите.",
                top = 6,
            )
        }
    }

    private fun pairingDialog(wirelessHost: EditText) {
        val fields = vertical(a, 14)
        fields.sub("На телевизоре откройте «Беспроводная отладка → Сопряжение устройства с помощью кода». Оставьте это окно открытым.")
        val ip = fields.input("IP, показанный рядом с кодом", wirelessHost.text.toString(),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val pairPort = fields.input("Порт из окна с кодом", type = InputType.TYPE_CLASS_NUMBER)
        val code = fields.input("Код из 6 цифр", type = InputType.TYPE_CLASS_NUMBER).apply {
            filters = arrayOf(InputFilter.LengthFilter(6))
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
        }
        val dialog = AlertDialog.Builder(a).setTitle("Сопряжение с телевизором")
            .setView(ScrollView(a).apply { addView(fields) })
            .setPositiveButton("Сопрячь", null).setNegativeButton("Отмена", null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val host = ip.text.toString().trim()
            val port = parsePort(pairPort.text.toString())
            val pin = code.text.toString()
            when {
                host.isEmpty() -> ip.error = "Введите IP телевизора"
                port == null -> pairPort.error = "Введите порт от 1 до 65535"
                pin.length != 6 || pin.any { it !in '0'..'9' } -> code.error = "Введите 6 цифр с экрана ТВ"
                else -> {
                    dialog.dismiss()
                    a.work("Выполняю сопряжение с телевизором…", {
                        try {
                            a.adb.pair(host, port, pin)
                        } catch (e: Exception) {
                            throw java.io.IOException("Проверьте IP, порт и код в открытом окне на ТВ. Если срок кода истёк, откройте окно заново.", e)
                        }
                    }) {
                        wirelessHost.setText(host)
                        a.prefs.edit().putString("wirelessHost", host).apply()
                        a.toast("Сопряжение выполнено. Введите порт с главного экрана беспроводной отладки и нажмите «Подключиться после сопряжения».")
                    }
                }
            }
        }
    }

    private fun parsePort(raw: String): Int? = raw.trim().toIntOrNull()?.takeIf { it in 1..65535 }

    private fun connect(hostRaw: String, portRaw: String, wireless: Boolean = false) {
        val host = hostRaw.trim()
        if (host.isEmpty()) { a.toast("Введите IP телевизора"); return }
        val port = parsePort(portRaw.ifBlank { if (wireless) "" else "5555" })
        if (port == null) { a.toast("Введите порт от 1 до 65535"); return }
        val message = if (wireless) "Подключаюсь по беспроводной отладке…"
        else "Подключаюсь к $host:$port… Если ТВ запросит разрешение на отладку, нажмите ОК."
        a.work(message, { a.adb.connect(host, port, wireless) }) { a.onConnected() }
    }

    private fun scan() {
        found.removeAllViews()
        found.sub("Ищу устройства с открытым портом 5555…", top = 6)
        a.work("Сканирую локальную сеть…", { NetScanner.scan() }) { list ->
            found.removeAllViews()
            if (list.isEmpty()) found.sub("Ничего не найдено. Проверьте, что на ТВ включена отладка по сети, или введите IP вручную.", top = 6)
            else {
                found.sub("Найдено:", top = 6)
                list.forEach { ip -> found.button("📺  $ip") { connect(ip, "5555") } }
            }
        }
    }

    companion object {
        fun explain(e: Throwable): String = when (e) {
            is AdbAuthException -> "Телевизор отклонил подключение. Подтвердите запрос «Разрешить отладку?» на экране ТВ и попробуйте снова."
            is AdbConnectException -> "Не удалось подключиться. Проверьте IP, что телефон и ТВ в одной сети и что на ТВ включена отладка по сети (порт 5555)."
            else -> e.message ?: e.javaClass.simpleName
        }
    }
}
