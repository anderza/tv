package app.tvdoctor.ui

import android.widget.LinearLayout
import app.tvdoctor.MainActivity
import app.tvdoctor.Screen
import app.tvdoctor.core.Category
import app.tvdoctor.core.Commands
import app.tvdoctor.core.Fix
import app.tvdoctor.core.KnownPackages
import app.tvdoctor.core.PackageState
import app.tvdoctor.core.Snapshot

class GoogleScreen(private val a: MainActivity) : Screen {
    private val page = Page(a)
    override val view get() = page.root

    override fun onShow() {
        val snapshot = a.snapshot
        if (snapshot == null) a.loadSnapshot { a.snapshot?.let(::render) }
        else render(snapshot)
    }

    private fun render(snapshot: Snapshot) = page.reset {
        button("‹ Настройки", Kind.GHOST) { a.go("settings") }
        h1("Реклама и Google")
        val packages = snapshot.packages.values.sortedBy { it.pkg }
        val ads = packages.filter {
            val category = KnownPackages.get(it.pkg)?.category
            category == Category.ADS || category == Category.TELEMETRY || KnownPackages.heuristic(it.pkg)
        }

        card {
            h2("Реклама и телеметрия")
            sub("Отключение пакетов убирает связанные с ними рекомендации и сбор данных. Встроенная реклама, например в видео YouTube, может остаться.")
            button("Настройки фильтра Private DNS", Kind.GHOST) { a.go("settings") }

            val safe = ads.filter {
                it.installed && it.enabled && KnownPackages.get(it.pkg)?.safe == true &&
                    !KnownPackages.isProtected(it.pkg, snapshot.currentLauncher)
            }
            if (safe.isNotEmpty()) button("Отключить проверенные модули (${safe.size})", Kind.PRIMARY) {
                val fixes = safe.map { Fix("Отключить ${it.pkg}", listOf(Commands.disable(it.pkg))) }
                a.confirmAndApply(fixes) { redraw() }
            }
            if (ads.isEmpty()) sub("Рекламные пакеты и телеметрия в списке ТВ не найдены.")
            ads.forEach { packageRow(it, snapshot) }
        }

        val play = snapshot.packages[PLAY_STORE]
        card {
            h2("Google Play Маркет")
            sub("Пока магазин отключён, через него недоступны покупки, установка и автообновления приложений.")
            if (play == null) sub("Пакет магазина на телевизоре не найден.")
            else packageRow(play, snapshot, store = true)
        }

        val adNames = ads.mapTo(HashSet()) { it.pkg }
        val google = packages.filter {
            it.pkg.startsWith("com.google.") && it.pkg !in adNames
        }
        card {
            h2("Компоненты Google")
            sub("Проверяйте назначение каждого пакета. Системные службы и текущий лаунчер отмечены как защищённые.")
            if (google.isEmpty()) sub("Компоненты Google в списке ТВ не найдены.")
            google.forEach { packageRow(it, snapshot) }
        }
    }

    private fun LinearLayout.packageRow(pkg: PackageState, snapshot: Snapshot, store: Boolean = false) {
        val known = KnownPackages.get(pkg.pkg)
        val protected = KnownPackages.isProtected(pkg.pkg, snapshot.currentLauncher) && !store
        divider()
        text(pkg.pkg, 14f, bold = true, top = 6)
        sub(when {
            !pkg.installed -> "Удалён для пользователя"
            !pkg.enabled -> "Отключён"
            protected -> "Включён · защищён"
            else -> "Включён"
        })
        known?.let { sub(it.note) }
        if (KnownPackages.heuristic(pkg.pkg)) sub("По имени похож на рекламный модуль. Проверьте назначение перед отключением.")
        if (protected && pkg.installed && pkg.enabled) return

        when {
            !pkg.installed -> button("Восстановить") {
                apply(Fix("Восстановить ${pkg.pkg}", listOf(Commands.restoreForUser(pkg.pkg))))
            }
            !pkg.enabled -> button("Включить") {
                apply(Fix("Включить ${pkg.pkg}", listOf(Commands.enable(pkg.pkg))))
            }
            else -> button(if (store) "Отключить магазин" else "Отключить", Kind.DANGER) {
                val note = when {
                    store -> "Магазин, покупки и автообновления через Google Play станут недоступны до повторного включения."
                    known == null -> "Назначение пакета не подтверждено. Включить его обратно можно здесь или в журнале."
                    else -> known.note
                }
                apply(Fix("Отключить ${pkg.pkg}", listOf(Commands.disable(pkg.pkg)), store || known?.safe != true, note))
            }
        }
    }

    private fun apply(fix: Fix) = a.confirmAndApply(listOf(fix)) { redraw() }

    private fun redraw() {
        if (a.currentId() == "google") a.snapshot?.let(::render)
    }

    private companion object {
        const val PLAY_STORE = "com.android.vending"
    }
}
