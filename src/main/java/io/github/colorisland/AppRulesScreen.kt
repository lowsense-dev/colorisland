package io.github.colorisland

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.widget.ImageView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject
import java.text.Collator
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

private data class AppItem(val info: ApplicationInfo, val label: String) { val pkg get() = info.packageName }

@Composable internal fun AppsScreen(prefs: UiPrefs, activity: MainActivity, open: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var apps by remember { mutableStateOf<List<AppItem>?>(null) }
    var error by remember { mutableStateOf(false) }
    DisposableEffect(activity) {
        val alive = AtomicBoolean(true)
        Thread({
            runCatching {
                val pm = activity.packageManager
                val collator = Collator.getInstance()
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
                    .map { AppItem(it, pm.getApplicationLabel(it).toString()) }
                    .sortedWith { a, b -> collator.compare(a.label, b.label) }
            }.onSuccess { result -> activity.runOnUiThread { if (alive.get()) apps = result } }
                .onFailure { activity.runOnUiThread { if (alive.get()) error = true } }
        }, "ColorIsland-apps").start()
        onDispose { alive.set(false) }
    }
    val selected = prefs.packages()
    val visible = apps.orEmpty().filter {
        (filter != 1 || it.pkg in selected) && (filter != 2 || it.info.flags and ApplicationInfo.FLAG_SYSTEM != 0) &&
            (it.label.contains(query, true) || it.pkg.contains(query, true))
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp).padding(top = 24.dp)) {
        Text(tr("Приложения", "Apps"), style = MaterialTheme.typography.headlineLarge)
        Text(tr("Выбрано: ${selected.size} · нажмите для настройки", "${selected.size} selected · tap an app to edit rules"),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp))
        OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth().testTag("app-search"),
            placeholder = { Text(tr("Имя или пакет приложения", "App name or package")) },
            leadingIcon = { LineIcon(11, MaterialTheme.colorScheme.onSurfaceVariant) }, shape = RoundedCornerShape(16.dp), singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 12.dp)) {
            listOf(tr("Все", "All"), tr("Выбраны", "Selected"), tr("Системные", "System")).forEachIndexed { index, name ->
                FilterChip(selected = filter == index, onClick = { filter = index }, label = { Text(name) })
            }
        }
        when {
            error -> Note(tr("Не удалось загрузить приложения. Откройте экран повторно.", "Could not load apps. Reopen this screen."))
            apps == null -> { LinearProgressIndicator(Modifier.fillMaxWidth()); Spacer(Modifier.height(16.dp)); Note(tr("Загрузка приложений", "Loading apps")) }
            visible.isEmpty() -> Note(tr("Приложения не найдены", "No apps found"))
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(visible, key = { it.pkg }) { item ->
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                        Row(Modifier.fillMaxWidth().testTag("app-${item.pkg}").clickable { open(item.pkg) }.padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            AndroidView(factory = { context -> ImageView(context).apply { importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO } },
                                update = { image -> image.setImageDrawable(item.info.loadIcon(activity.packageManager)) }, modifier = Modifier.size(40.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(item.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.pkg, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (prefs.rule(item.pkg).length() > 0) Text(tr("Свои правила", "Custom rules"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                            Switch(item.pkg in selected, { checked -> prefs.set(Settings.PACKAGES, selected.toMutableSet().apply { if (checked) add(item.pkg) else remove(item.pkg) }) },
                                modifier = Modifier.testTag("app-${item.pkg}-switch"))
                        }
                    }
                }
            }
        }
    }
}

@Composable internal fun AppRulesScreen(prefs: UiPrefs, activity: MainActivity, pkg: String, back: () -> Unit) {
    val label = remember(pkg) { runCatching { activity.packageManager.getApplicationLabel(activity.packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))).toString() }.getOrDefault(pkg) }
    val rule = prefs.rule(pkg)
    var edit by remember { mutableStateOf<String?>(null) }
    var reset by remember { mutableStateOf(false) }
    fun set(key: String, value: Any?) {
        runCatching {
            val updated = JSONObject(prefs.rule(pkg).toString())
            if (value == null) updated.remove(key) else updated.put(key, value)
            prefs.setRule(pkg, updated)
        }.onFailure { activity.message = it.message }
    }
    ScreenColumn(label, pkg) {
        TextButton(onClick = back, contentPadding = PaddingValues(0.dp), modifier = Modifier.testTag("app-back")) {
            LineIcon(10, MaterialTheme.colorScheme.primary); Spacer(Modifier.width(8.dp)); Text(tr("Приложения", "Apps"))
        }
        SettingGroup {
            ToggleRow(tr("Показывать в Fluid Cloud", "Show in Fluid Cloud"), checked = pkg in prefs.packages(), change = { checked ->
                prefs.set(Settings.PACKAGES, prefs.packages().toMutableSet().apply { if (checked) add(pkg) else remove(pkg) })
            }, tag = "app-enabled")
            DividerLine()
            ChoiceRow(tr("Режим", "Mode"), rule.optInt("mode", -1) + 1, listOf(tr("Общий режим", "Use default")) + modes()) { set("mode", if (it == 0) null else it - 1) }
            DividerLine()
            ChoiceRow(tr("Шаблон", "Template"), rule.optInt("template", -1) + 1, listOf(tr("Общий шаблон", "Use default")) + templates()) { set("template", if (it == 0) null else it - 1) }
            DividerLine()
            ChoiceRow(tr("Кнопки действий", "Action buttons"), if (!rule.has("actions")) 0 else if (rule.optBoolean("actions")) 1 else 2,
                listOf(tr("Общая настройка", "Use default"), tr("Показывать", "Show"), tr("Скрывать", "Hide"))) { set("actions", if (it == 0) null else it == 1) }
            DividerLine()
            ChoiceRow(tr("Экран блокировки", "Lock screen"), if (!rule.has("lockscreen")) 0 else if (rule.optBoolean("lockscreen")) 1 else 2,
                listOf(tr("Общая настройка", "Use default"), tr("Разрешить", "Allow"), tr("Не добавлять", "Do not add"))) { set("lockscreen", if (it == 0) null else it == 1) }
        }
        SectionLabel(tr("Текст карточки", "Card text"))
        SettingGroup {
            ActionRow(tr("Заголовок", "Title"), rule.optString("title").ifBlank { tr("Исходный заголовок", "Original title") }) { edit = "title" }
            DividerLine()
            ActionRow(tr("Описание", "Description"), rule.optString("text").ifBlank { tr("Исходный текст", "Original text") }) { edit = "text" }
        }
        Note(tr("Подстановки: {title}, {text}, {app}, {progress}\nПустое поле сохраняет текст приложения.",
            "Variables: {title}, {text}, {app}, {progress}\nLeave blank to keep the app's text."))
        SectionLabel(tr("Исключения", "Exclusions"))
        SettingGroup {
            ActionRow(tr("Каналы уведомлений", "Notification channels"), rule.optString("channels").ifBlank { tr("Все каналы разрешены", "All channels allowed") }) { edit = "channels" }
            DividerLine()
            ActionRow(tr("Слова и фразы", "Words and phrases"), rule.optString("keywords").ifBlank { tr("Нет исключений", "No exclusions") }) { edit = "keywords" }
            DividerLine()
            ActionRow(tr("Настройки уведомлений", "Notification settings"), tr("Открыть системные настройки приложения", "Open this app's system settings"), 5) { activity.openNotificationSettings(pkg) }
        }
        SectionLabel(tr("Цвет карточки", "Card color"))
        SettingGroup { ColorChoices(tr("Свой цвет для приложения", "App-specific color"), rule.optInt("color")) { set("color", if (it == 0) null else it) } }
        Note(tr("A — общий цвет. Исходное уведомление в шторке не меняется.", "A uses the global color. The original notification in the shade keeps its content."))
        OutlinedButton(onClick = { reset = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text(tr("Сбросить правила приложения", "Reset app rules")) }
    }
    if (edit != null) {
        val field = edit!!
        val title = when (field) { "title" -> tr("Заголовок", "Title"); "text" -> tr("Описание", "Description"); "channels" -> tr("Исключить каналы", "Exclude channels"); else -> tr("Исключить слова", "Exclude words") }
        val hint = when (field) {
            "channels" -> tr("Идентификаторы каналов, по одному на строку. Совпадение целиком.", "Channel IDs, one per line. Exact match.")
            "keywords" -> tr("Одна фраза на строку, без учёта регистра", "One phrase per line, case insensitive")
            else -> tr("{title} · {text} · {app} · {progress}", "{title} · {text} · {app} · {progress}")
        }
        TextEditDialog(title, rule.optString(field), hint, { edit = null }) { set(field, it.ifBlank { null }); edit = null }
    }
    if (reset) AlertDialog(onDismissRequest = { reset = false }, title = { Text(tr("Сбросить правила?", "Reset rules?")) },
        text = { Text(tr("Приложение перейдёт на общие настройки.", "The app will use global settings.")) },
        confirmButton = { TextButton(onClick = { prefs.setRule(pkg, JSONObject()); reset = false }) { Text(tr("Сбросить", "Reset")) } },
        dismissButton = { TextButton(onClick = { reset = false }) { Text(tr("Отмена", "Cancel")) } })
}
