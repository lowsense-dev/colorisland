package io.github.colorisland

import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import org.json.JSONObject
import kotlin.math.roundToInt

internal class UiPrefs(val source: SharedPreferences) {
    var values: Map<String, *> by mutableStateOf(source.all.toMap())
    val listener = SharedPreferences.OnSharedPreferenceChangeListener { p, _ -> values = p.all.toMap() }
    fun value(key: String): Any {
        val fallback = Settings.DEFAULTS.getValue(key)
        return values[Settings.PREFIX + key]?.takeIf { Settings.sameType(fallback, it) } ?: fallback
    }
    fun bool(key: String) = value(key) as Boolean
    fun int(key: String) = value(key) as Int
    fun text(key: String) = value(key) as String
    @Suppress("UNCHECKED_CAST") fun packages() = value(Settings.PACKAGES) as Set<String>
    fun set(key: String, value: Any) { Settings.put(source.edit(), Settings.PREFIX + key, value).apply() }
    private fun rules() = runCatching { JSONObject(text(Settings.RULES)) }.getOrElse { JSONObject() }
    fun rule(pkg: String): JSONObject = rules().optJSONObject(pkg) ?: JSONObject()
    fun setRule(pkg: String, rule: JSONObject) {
        val rules = rules()
        if (rule.length() == 0) rules.remove(pkg) else rules.put(pkg, rule)
        SettingsBackup.validateRules(rules)
        set(Settings.RULES, rules.toString())
    }
}

@Composable internal fun tr(ru: String, en: String): String =
    if (LocalConfiguration.current.locales[0].language == "ru") ru else en

private val LightPalette = lightColorScheme(
    primary = Color(0xFF12634D), onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2E9), onPrimaryContainer = Color(0xFF154D3D),
    background = Color(0xFFF4F5F7), onBackground = Color(0xFF191C20),
    surface = Color.White, onSurface = Color(0xFF191C20),
    surfaceVariant = Color(0xFFEBEDF0), onSurfaceVariant = Color(0xFF626971),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF7F8FA),
    surfaceContainer = Color(0xFFF1F3F5), surfaceContainerHigh = Color(0xFFEBEDF0),
    surfaceContainerHighest = Color(0xFFE3E6EA), surfaceDim = Color(0xFFDEE1E5), surfaceBright = Color.White,
    outline = Color(0xFFD6DADF), outlineVariant = Color(0xFFE8EAEE),
    inverseSurface = Color(0xFF252A2E), inverseOnSurface = Color(0xFFF1F3F5),
    secondaryContainer = Color(0xFFE0F2E9), onSecondaryContainer = Color(0xFF12634D)
)
private val DarkPalette = darkColorScheme(
    primary = Color(0xFFB0E3CC), onPrimary = Color(0xFF102D23),
    primaryContainer = Color(0xFF203E33), onPrimaryContainer = Color(0xFFB0E3CC),
    background = Color(0xFF111315), onBackground = Color(0xFFEDEFF2),
    surface = Color(0xFF1D2023), onSurface = Color(0xFFEDEFF2),
    surfaceVariant = Color(0xFF2A2E32), onSurfaceVariant = Color(0xFFA1A7AF),
    surfaceContainerLowest = Color(0xFF0C0E10), surfaceContainerLow = Color(0xFF191C1F),
    surfaceContainer = Color(0xFF1D2023), surfaceContainerHigh = Color(0xFF282C30),
    surfaceContainerHighest = Color(0xFF33383D), surfaceDim = Color(0xFF111315), surfaceBright = Color(0xFF363B40),
    outline = Color(0xFF454B52), outlineVariant = Color(0xFF30353A),
    inverseSurface = Color(0xFFE3E6EA), inverseOnSurface = Color(0xFF252A2E),
    secondaryContainer = Color(0xFF283F35), onSecondaryContainer = Color(0xFFB0E3CC)
)

@Composable internal fun ColorIslandUi(activity: MainActivity, preferences: SharedPreferences) {
    val prefs = remember { UiPrefs(preferences) }
    DisposableEffect(preferences) {
        preferences.registerOnSharedPreferenceChangeListener(prefs.listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(prefs.listener) }
    }
    val dark = when (prefs.int(Settings.THEME)) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    SideEffect {
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var appPackage by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val message = activity.message
    LaunchedEffect(message) { if (message != null) { snackbar.showSnackbar(message); activity.message = null } }
    BackHandler(page != 0 || appPackage != null) { if (appPackage != null) appPackage = null else page = 0 }
    MaterialTheme(colorScheme = if (dark) DarkPalette else LightPalette, typography = Typography(
        headlineLarge = androidx.compose.ui.text.TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Medium),
        titleLarge = androidx.compose.ui.text.TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium),
        titleMedium = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
        bodyLarge = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
        bodyMedium = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
        labelLarge = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
    )) {
        val titles = listOf(tr("Обзор", "Overview"), tr("Приложения", "Apps"), tr("Оформление", "Appearance"), tr("Ещё", "More"))
        Scaffold(containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (appPackage == null) NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                    titles.forEachIndexed { index, title ->
                        NavigationBarItem(selected = page == index, onClick = { page = index },
                            icon = { LineIcon(index, if (page == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) },
                            label = { Text(title, maxLines = 1) }, modifier = Modifier.testTag("nav-$index"))
                    }
                }
            }) { insets ->
            Box(Modifier.padding(insets).fillMaxSize()) {
                when {
                    appPackage != null -> AppRulesScreen(prefs, activity, appPackage!!) { appPackage = null }
                    page == 0 -> Overview(prefs, activity) { page = it }
                    page == 1 -> AppsScreen(prefs, activity) { appPackage = it }
                    page == 2 -> Appearance(prefs)
                    else -> MoreScreen(prefs, activity)
                }
            }
        }
        if (activity.pendingBackup != null) AlertDialog(onDismissRequest = { activity.pendingBackup = null },
            title = { Text(tr("Восстановить настройки?", "Restore settings?")) },
            text = { Text(tr("Текущие правила, выбранные приложения и оформление будут заменены настройками из файла.",
                "Current rules, selected apps and appearance will be replaced by the settings in this file.")) },
            confirmButton = { TextButton(onClick = { activity.restoreSettings() }) { Text(tr("Восстановить", "Restore")) } },
            dismissButton = { TextButton(onClick = { activity.pendingBackup = null }) { Text(tr("Отмена", "Cancel")) } })
    }
}

@Composable private fun Overview(prefs: UiPrefs, activity: MainActivity, navigate: (Int) -> Unit) {
    ScreenColumn("ColorIsland", tr("Fluid Cloud под ваши приложения", "Fluid Cloud for your apps")) {
        IslandPreview(prefs)
        SettingGroup {
            ToggleRow(tr("Включить ColorIsland", "Enable ColorIsland"),
                tr("Применять правила к выбранным приложениям", "Apply rules to selected apps"),
                prefs.bool(Settings.ENABLED), { prefs.set(Settings.ENABLED, it) }, "module-enabled")
        }
        StatusCard(activity)
        SectionLabel(tr("Уведомления", "Notifications"))
        SettingGroup {
            ActionRow(tr("Приложения", "Apps"), tr("Выбрано: ${prefs.packages().size} · индивидуальные правила", "${prefs.packages().size} selected · individual rules"), 1) { navigate(1) }
            DividerLine()
            ChoiceRow(tr("Режим по умолчанию", "Default mode"), prefs.int(Settings.MODE), modes()) { prefs.set(Settings.MODE, it) }
            DividerLine()
            ToggleRow(tr("Прогресс загрузок", "Download progress"), tr("Штатная шкала и исходные кнопки уведомления", "Native progress bar and original notification actions"), prefs.bool(Settings.PROGRESS), { prefs.set(Settings.PROGRESS, it) })
            DividerLine()
            ToggleRow(tr("Кнопки действий", "Action buttons"), tr("Пауза, продолжить и другие действия приложения", "Pause, resume and other actions supplied by the app"), prefs.bool(Settings.ACTIONS), { prefs.set(Settings.ACTIONS, it) })
            DividerLine()
            ToggleRow(tr("Экран блокировки", "Lock screen"), tr("С учётом штатных ограничений приватности", "Subject to native privacy settings"), prefs.bool(Settings.LOCKSCREEN), { prefs.set(Settings.LOCKSCREEN, it) })
        }
        Button(onClick = { activity.demo() }, shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("demo-progress")) {
            LineIcon(4, MaterialTheme.colorScheme.onPrimary)
            Spacer(Modifier.width(12.dp))
            Text(tr("Проверить островок", "Test the island"))
        }
        Note(tr("Тест отправит загрузку с паузой и отменой. Для показа нужен активный модуль в SystemUI.",
            "The test posts a download with pause and cancel actions. Showing it in Fluid Cloud requires the module in SystemUI."))
    }
}

@Composable private fun StatusCard(activity: MainActivity) {
    val ready = activity.moduleStatus == R.string.ready
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant))
                Spacer(Modifier.width(8.dp))
                Text(tr("Состояние модуля", "Module status"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { activity.syncSettings() }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text(tr("Обновить", "Refresh")) }
            }
            Text(activity.getString(activity.moduleStatus), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("module-status"))
            if (!ready) Text(tr("1  Включите модуль в LSPosed API 102\n2  Выберите SystemUI и перезагрузите устройство",
                "1  Enable the module in LSPosed API 102\n2  Select SystemUI and reboot the device"), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable internal fun IslandPreview(prefs: UiPrefs) {
    val tint = prefs.int(Settings.CAPSULE_COLOR).takeIf { it != 0 }?.let { Color(it) } ?: Color(0xFF111614)
    val card = prefs.int(Settings.COLOR).takeIf { it != 0 }?.let { Color(it) } ?: Color(0xFF1B2924)
    val scale = prefs.int(Settings.TEXT_SCALE) / 100f
    val compact = prefs.int(Settings.TEMPLATE) == 2
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.testTag("island-preview")) {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text(tr("Предпросмотр", "Preview"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.Start))
            Row(Modifier.clip(RoundedCornerShape(28.dp)).background(tint).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LineIcon(4, Color(0xFFB4E6CF))
                Text("ColorOS 17", color = Color.White, fontSize = (14 * scale).sp, fontWeight = FontWeight.Medium)
                Text("68%", color = Color(0xFFB4E6CF), fontSize = (14 * scale).sp)
            }
            if (prefs.int(Settings.SURFACES) != 1) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(card).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = .08f)), contentAlignment = Alignment.Center) { LineIcon(4, Color(0xFFB4E6CF)) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("ColorOS 17.0", fontSize = (16 * scale).sp, color = Color.White, fontWeight = FontWeight.Medium)
                        if (!compact) Text(tr("Загрузка обновления · 68%", "Downloading update · 68%"), fontSize = (12 * scale).sp, color = Color(0xFFC0CBC5))
                    }
                }
                if (prefs.int(Settings.TEMPLATE) == 0 && prefs.bool(Settings.PROGRESS)) {
                    LinearProgressIndicator(progress = { .68f }, modifier = Modifier.fillMaxWidth().height(4.dp), color = Color(0xFFB4E6CF), trackColor = Color.White.copy(alpha = .12f), gapSize = 0.dp, drawStopIndicator = {})
                }
                if (prefs.bool(Settings.ACTIONS)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(tr("Пауза", "Pause"), tr("Отмена", "Cancel")).forEach { label ->
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = .08f)).padding(12.dp), contentAlignment = Alignment.Center) {
                            Text(label, color = Color.White, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun Appearance(prefs: UiPrefs) {
    ScreenColumn(tr("Оформление", "Appearance"), tr("Капсула, карточка и материалы", "Capsule, card and materials")) {
        IslandPreview(prefs)
        SectionLabel(tr("Шаблон", "Template"))
        SettingGroup {
            ChoiceRow(tr("Карточка уведомления", "Notification card"), prefs.int(Settings.TEMPLATE), templates()) { prefs.set(Settings.TEMPLATE, it) }
            DividerLine()
            ChoiceRow(tr("Где показывать", "Show on"), prefs.int(Settings.SURFACES), listOf(tr("Все штатные поверхности", "All native surfaces"), tr("Только капсула", "Capsule only"), tr("Капсула и карточка", "Capsule and card"))) { prefs.set(Settings.SURFACES, it) }
            DividerLine()
            ToggleRow(tr("Проценты в тексте", "Progress percentage"), tr("Добавлять значение прогресса к тексту", "Append progress to notification text"), prefs.bool(Settings.PERCENT), { prefs.set(Settings.PERCENT, it) })
        }
        SectionLabel(tr("Цвета", "Colors"))
        SettingGroup {
            ColorChoices(tr("Капсула", "Capsule"), prefs.int(Settings.CAPSULE_COLOR)) { prefs.set(Settings.CAPSULE_COLOR, it) }
            DividerLine()
            ColorChoices(tr("Карточка", "Card"), prefs.int(Settings.COLOR)) { prefs.set(Settings.COLOR, it) }
        }
        Note(tr("Цвет капсулы, размер текста и размытие меняют Fluid Cloud целиком. Цвет карточки применяется к выбранным уведомлениям.",
            "Capsule color, text size and blur affect Fluid Cloud globally. Card color applies to selected notifications."))
        SectionLabel(tr("Материалы и текст", "Materials and type"))
        SettingGroup {
            SliderRow(tr("Размер текста", "Text size"), prefs.int(Settings.TEXT_SCALE), 80..130, "${prefs.int(Settings.TEXT_SCALE)}%") { prefs.set(Settings.TEXT_SCALE, it) }
            DividerLine()
            ToggleRow(tr("Своё размытие", "Custom blur"), tr("Использовать штатный движок размытия ColorOS", "Use the native ColorOS blur engine"), prefs.int(Settings.BLUR) >= 0, { prefs.set(Settings.BLUR, if (it) 240 else -1) })
            if (prefs.int(Settings.BLUR) >= 0) SliderRow(tr("Радиус размытия", "Blur radius"), prefs.int(Settings.BLUR), 0..540, "${prefs.int(Settings.BLUR)} px") { prefs.set(Settings.BLUR, it) }
        }
        Note(tr("Размытие зависит от поддержки прошивкой. Предпросмотр показывает композицию; материал отрисовывает SystemUI.",
            "Blur depends on firmware support. The preview shows composition; SystemUI renders the material."))
        SectionLabel(tr("Тема приложения", "App theme"))
        SettingGroup { ChoiceRow(tr("Тема", "Theme"), prefs.int(Settings.THEME), listOf(tr("Как в системе", "System"), tr("Светлая", "Light"), tr("Тёмная", "Dark"))) { prefs.set(Settings.THEME, it) } }
    }
}

@Composable private fun MoreScreen(prefs: UiPrefs, activity: MainActivity) {
    var editor by remember { mutableStateOf<String?>(null) }
    var preset by remember { mutableStateOf<Int?>(null) }
    ScreenColumn(tr("Ещё", "More"), tr("Фильтры, события и инструменты", "Filters, events and tools")) {
        SectionLabel(tr("Фильтрация", "Filtering"))
        SettingGroup {
            ActionRow(tr("Исключить по словам", "Exclude by text"), prefs.text(Settings.KEYWORDS).ifBlank { tr("Нет исключений", "No exclusions") }, 5) { editor = Settings.KEYWORDS }
            DividerLine()
            ToggleRow(tr("Тихие часы", "Quiet hours"), tr("Не добавлять уведомления в Fluid Cloud", "Stop adding notifications to Fluid Cloud"), prefs.bool(Settings.QUIET), { prefs.set(Settings.QUIET, it) })
            if (prefs.bool(Settings.QUIET)) {
                DividerLine()
                TimeRow(tr("Начало", "Start"), prefs.int(Settings.QUIET_START)) { prefs.set(Settings.QUIET_START, it) }
                DividerLine()
                TimeRow(tr("Конец", "End"), prefs.int(Settings.QUIET_END)) { prefs.set(Settings.QUIET_END, it) }
            }
            DividerLine()
            SliderRow(tr("Обычные уведомления", "Transient notifications"), prefs.int(Settings.DURATION), 5..120, "${prefs.int(Settings.DURATION)} ${tr("с", "s")}") { prefs.set(Settings.DURATION, it) }
        }
        Note(tr("Лимит времени применяется к обычным уведомлениям и событиям. Загрузки и постоянные уведомления живут до завершения.",
            "The time limit applies to transient notifications and events. Downloads and ongoing notifications remain until finished."))
        SectionLabel(tr("Дополнительные события", "Extra events"))
        SettingGroup {
            ToggleRow(tr("Toast в островке", "Toasts in the island"), tr("Дублировать короткие сообщения выбранных приложений", "Mirror short messages from selected apps"), prefs.bool(Settings.TOASTS), { prefs.set(Settings.TOASTS, it); if (it) activity.notificationAccess() })
            DividerLine()
            ToggleRow(tr("Подключение зарядки", "Charging connected"), tr("Короткая карточка с уровнем заряда", "A short card with the battery level"), prefs.bool(Settings.CHARGING), { prefs.set(Settings.CHARGING, it); if (it) activity.notificationAccess() })
            DividerLine()
            ToggleRow(tr("Bluetooth", "Bluetooth"), tr("Подключение и отключение устройств", "Device connections and disconnections"), prefs.bool(Settings.BLUETOOTH), { prefs.set(Settings.BLUETOOTH, it); if (it) activity.notificationAccess() })
        }
        SectionLabel(tr("Наборы настроек", "Presets"))
        SettingGroup {
            ActionRow(tr("Только загрузки", "Downloads only"), tr("Прогресс, кнопки, без экрана блокировки", "Progress and actions, no lock screen"), 4) { preset = 0 }
            DividerLine()
            ActionRow(tr("Повседневный", "Everyday"), tr("Постоянные уведомления и прогресс", "Ongoing notifications and progress"), 0) { preset = 1 }
            DividerLine()
            ActionRow(tr("Компактный", "Compact"), tr("Только капсула, без кнопок", "Capsule only, without actions"), 2) { preset = 2 }
        }
        SectionLabel(tr("Проверка", "Test notifications"))
        SettingGroup {
            ActionRow(tr("Загрузка с управлением", "Download with controls"), tr("Пауза, продолжить, отмена", "Pause, resume, cancel"), 4) { activity.demo(0) }
            DividerLine()
            ActionRow(tr("Обычное уведомление", "Plain notification"), tr("Проверить шаблоны и текст", "Check templates and text"), 5) { activity.demo(1) }
            DividerLine()
            ActionRow(tr("Зарядка", "Charging"), tr("Включит событие зарядки и отправит пример", "Enable charging events and post a sample"), 6) { activity.demo(3) }
        }
        SectionLabel(tr("Данные и диагностика", "Data and diagnostics"))
        SettingGroup {
            ActionRow(tr("Экспорт настроек", "Export settings"), tr("Приложения, правила и оформление в JSON", "Apps, rules and appearance as JSON"), 7) { activity.exportSettings() }
            DividerLine()
            ActionRow(tr("Импорт настроек", "Import settings"), tr("Проверка файла перед восстановлением", "Validate a file before restoring"), 4) { activity.importSettings() }
            DividerLine()
            ActionRow(tr("Диагностика", "Diagnostics"), tr("Скопировать версию, прошивку и состояние", "Copy version, firmware and status"), 3) { activity.copyDiagnostics() }
            DividerLine()
            ActionRow(tr("Разрешение уведомлений", "Notification permission"), tr("Нужно для событий и тестов", "Required for events and tests"), 5) { activity.openNotificationSettings() }
        }
        Text("ColorIsland ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
        Note(tr("Модуль для ColorOS 17 · libxposed API 102\nСоздан по задаче переноса HyperIsland · GPL-3.0\nПолное совпадение с функциями HyperIsland пока не достигнуто.",
            "ColorOS 17 module · libxposed API 102\nBased on the HyperIsland porting task · GPL-3.0\nFull HyperIsland feature parity has not yet been reached."))
    }
    if (editor != null) TextEditDialog(tr("Исключить по словам", "Exclude by text"), prefs.text(editor!!),
        tr("Одна фраза на строку, без учёта регистра", "One phrase per line, case insensitive"),
        { editor = null }) { prefs.set(editor!!, it); editor = null }
    if (preset != null) AlertDialog(onDismissRequest = { preset = null }, title = { Text(tr("Применить набор?", "Apply preset?")) },
        text = { Text(tr("Изменятся общие правила показа. Выбранные приложения, их индивидуальные правила и цвета сохранятся.",
            "This changes default display rules. Selected apps, their individual rules and colors are kept.")) },
        confirmButton = { TextButton(onClick = {
            val editor = prefs.source.edit()
            Settings.put(editor, Settings.PREFIX + Settings.MODE, if (preset == 0) 0 else 1)
            Settings.put(editor, Settings.PREFIX + Settings.SURFACES, if (preset == 2) 1 else 0)
            Settings.put(editor, Settings.PREFIX + Settings.ACTIONS, preset != 2)
            Settings.put(editor, Settings.PREFIX + Settings.TEMPLATE, if (preset == 2) 2 else 0)
            Settings.put(editor, Settings.PREFIX + Settings.LOCKSCREEN, false)
            Settings.put(editor, Settings.PREFIX + Settings.PROGRESS, true)
            editor.apply(); preset = null
        }) { Text(tr("Применить", "Apply")) } }, dismissButton = { TextButton(onClick = { preset = null }) { Text(tr("Отмена", "Cancel")) } })
}

@Composable internal fun ScreenColumn(title: String, subtitle: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(top = 24.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.headlineLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        content()
    }
}

@Composable internal fun SettingGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) { Column(content = content) }
}
@Composable internal fun SectionLabel(text: String) { Text(text, modifier = Modifier.padding(start = 4.dp, top = 8.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
@Composable internal fun Note(text: String) { Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp)) }
@Composable internal fun DividerLine() { HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant) }

@Composable internal fun ToggleRow(title: String, subtitle: String = "", checked: Boolean, change: (Boolean) -> Unit, tag: String = title) {
    Row(Modifier.fillMaxWidth().testTag(tag).toggleable(value = checked, role = Role.Switch, onValueChange = change).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null, modifier = Modifier.testTag("$tag-switch"))
    }
}

@Composable internal fun ActionRow(title: String, subtitle: String, icon: Int = -1, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = click).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        if (icon >= 0) LineIcon(icon, MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        LineIcon(8, MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable internal fun ChoiceRow(title: String, selected: Int, choices: List<String>, change: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ActionRow(title, choices.getOrElse(selected) { choices.first() }) { open = true }
    if (open) AlertDialog(onDismissRequest = { open = false }, title = { Text(title) },
        text = { Column { choices.forEachIndexed { index, label -> Row(Modifier.fillMaxWidth().clickable { change(index); open = false }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(index == selected, onClick = { change(index); open = false }); Text(label, style = MaterialTheme.typography.bodyLarge)
        } } } }, confirmButton = { TextButton(onClick = { open = false }) { Text(tr("Закрыть", "Close")) } })
}

@Composable private fun SliderRow(title: String, value: Int, range: IntRange, label: String, change: (Int) -> Unit) {
    var draft by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row { Text(title, modifier = Modifier.weight(1f)); Text(label, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge) }
        Slider(value = draft, onValueChange = { draft = it }, onValueChangeFinished = { change(draft.roundToInt()) }, valueRange = range.first.toFloat()..range.last.toFloat())
    }
}

@Composable internal fun ColorChoices(title: String, value: Int, change: (Int) -> Unit) {
    val colors = listOf(0, 0xFF111614.toInt(), 0xFF183B30.toInt(), 0xFF18344E.toInt(), 0xFF4B2E28.toInt(), 0xFF393149.toInt())
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            colors.forEachIndexed { index, color ->
                val label = if (color == 0) tr("Штатный цвет", "Native color") else "${tr("Цвет", "Color")} $index"
                Box(Modifier.size(48.dp).clickable(role = Role.RadioButton) { change(color) }.semantics { contentDescription = label }
                    .padding(4.dp).clip(CircleShape).background(if (color == 0) MaterialTheme.colorScheme.surfaceVariant else Color(color))
                    .border(if (color == value) 2.dp else 0.dp, if (color == value) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape),
                    contentAlignment = Alignment.Center) {
                    if (color == 0) Text("A", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else if (color == value) LineIcon(9, Color.White)
                }
            }
        }
    }
}

@Composable internal fun TextEditDialog(title: String, initial: String, hint: String, dismiss: () -> Unit, save: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(text, { if (it.length <= 2048) text = it }, minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth().testTag("text-editor"), shape = RoundedCornerShape(12.dp))
        }
    }, confirmButton = { TextButton(onClick = { save(text) }) { Text(tr("Сохранить", "Save")) } },
        dismissButton = { TextButton(onClick = dismiss) { Text(tr("Отмена", "Cancel")) } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun TimeRow(title: String, minute: Int, change: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ActionRow(title, "%02d:%02d".format(java.util.Locale.ROOT, minute / 60, minute % 60)) { open = true }
    if (open) {
        val state = rememberTimePickerState(minute / 60, minute % 60, true)
        AlertDialog(onDismissRequest = { open = false }, title = { Text(title) }, text = { TimeInput(state) },
            confirmButton = { TextButton(onClick = { change(state.hour * 60 + state.minute); open = false }) { Text(tr("Сохранить", "Save")) } },
            dismissButton = { TextButton(onClick = { open = false }) { Text(tr("Отмена", "Cancel")) } })
    }
}

@Composable internal fun modes() = listOf(tr("Только прогресс", "Progress only"), tr("Постоянные и прогресс", "Ongoing and progress"), tr("Все уведомления", "All notifications"))
@Composable internal fun templates() = listOf(tr("Авто: текст или прогресс", "Auto: text or progress"), tr("Текстовая карточка", "Text card"), tr("Компактный заголовок", "Compact title"))

@Composable internal fun LineIcon(kind: Int, color: Color, modifier: Modifier = Modifier) {
    if (kind == 4) {
        Icon(painter = painterResource(R.drawable.ic_download), contentDescription = null,
            tint = color, modifier = modifier.size(24.dp))
        return
    }
    Canvas(modifier.size(20.dp)) {
        val stroke = 1.6.dp.toPx()
        fun line(x: Float, y: Float, x2: Float, y2: Float) = drawLine(color, Offset(size.width * x, size.height * y), Offset(size.width * x2, size.height * y2), stroke, StrokeCap.Round)
        fun rect(x: Float, y: Float, w: Float, h: Float, r: Float = .1f) = drawRoundRect(color, Offset(size.width * x, size.height * y), Size(size.width * w, size.height * h), CornerRadius(size.width * r), style = Stroke(stroke))
        when (kind) {
            0 -> { rect(.08f, .3f, .84f, .4f, .2f); drawCircle(color, size.width * .035f, Offset(size.width * .3f, size.height * .5f)) }
            1 -> { rect(.12f, .12f, .3f, .3f); rect(.58f, .12f, .3f, .3f); rect(.12f, .58f, .3f, .3f); rect(.58f, .58f, .3f, .3f) }
            2 -> { line(.15f,.2f,.85f,.2f); line(.15f,.5f,.85f,.5f); line(.15f,.8f,.85f,.8f); drawCircle(color, size.width*.08f, Offset(size.width*.35f,size.height*.2f)); drawCircle(color, size.width*.08f, Offset(size.width*.65f,size.height*.5f)); drawCircle(color, size.width*.08f, Offset(size.width*.4f,size.height*.8f)) }
            3 -> { repeat(3) { drawCircle(color, size.width*.06f, Offset(size.width*(.2f+it*.3f), size.height*.5f)) } }
            5 -> { rect(.12f,.15f,.76f,.62f); line(.28f,.35f,.72f,.35f); line(.28f,.55f,.56f,.55f); line(.28f,.77f,.28f,.9f) }
            6 -> { rect(.2f,.15f,.6f,.7f); line(.4f,.05f,.6f,.05f); line(.55f,.28f,.4f,.52f); line(.4f,.52f,.6f,.52f); line(.6f,.52f,.45f,.72f) }
            7 -> { line(.5f,.65f,.5f,.1f); line(.3f,.3f,.5f,.1f); line(.7f,.3f,.5f,.1f); line(.15f,.65f,.15f,.9f); line(.15f,.9f,.85f,.9f); line(.85f,.65f,.85f,.9f) }
            8 -> { line(.4f,.25f,.65f,.5f); line(.65f,.5f,.4f,.75f) }
            9 -> { line(.2f,.5f,.42f,.72f); line(.42f,.72f,.8f,.28f) }
            10 -> { line(.65f,.2f,.35f,.5f); line(.35f,.5f,.65f,.8f) }
            11 -> { drawCircle(color, size.width*.28f, Offset(size.width*.43f,size.height*.43f), style=Stroke(stroke)); line(.65f,.65f,.9f,.9f) }
        }
    }
}
