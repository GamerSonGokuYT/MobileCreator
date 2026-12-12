package app.mcreatormobile.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import app.mcreatormobile.core.BugReport
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.res.stringResource
import app.mcreatormobile.BuildConfig
import app.mcreatormobile.R
import app.mcreatormobile.core.ThemeMode
import app.mcreatormobile.ui.common.AppTopBar
import app.mcreatormobile.ui.theme.AccentChoices
import app.mcreatormobile.ui.theme.ThemePreset
import app.mcreatormobile.ui.theme.ThemePresets

private val Languages = listOf(
    "en" to "English", "tr" to "Türkçe", "de" to "Deutsch", "fr" to "Français", "es" to "Español",
    "pt-PT" to "Português (Portugal)", "pt-BR" to "Português (Brasil)", "ru" to "Русский",
    "zh-Hans" to "简体中文", "zh-Hant" to "繁體中文", "ja" to "日本語", "ko" to "한국어",
    "it" to "Italiano", "pl" to "Polski", "ar" to "العربية", "hi" to "हिन्दी",
    "id" to "Bahasa Indonesia", "nl" to "Nederlands", "uk" to "Українська", "vi" to "Tiếng Việt",
)

@Composable
fun SettingsScreen(onBack: () -> Unit, vm: SettingsViewModel = viewModel()) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var languageDialog by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    var licensesOpen by remember { mutableStateOf(false) }
    var guideOpen by remember { mutableStateOf(false) }
    var advancedOpen by remember { mutableStateOf(false) }
    var heapDraft by remember(s.gradleHeapMb) { mutableStateOf(s.gradleHeapMb.toFloat()) }
    var workersDraft by remember(s.gradleWorkers) { mutableStateOf(s.gradleWorkers.toFloat()) }
    var timeoutDraft by remember(s.buildTimeoutMinutes) { mutableStateOf(s.buildTimeoutMinutes.toFloat()) }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) vm.setExportFolder(uri)
    }
    Scaffold(topBar = { AppTopBar(stringResource(R.string.settings), onBack) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            AnimatedVisibility(true, enter = if (s.animationsEnabled) fadeIn() + slideInVertically { it / 5 } else EnterTransition.None) {
                Column {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.settings_screen_subtitle), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            SettingsCard(stringResource(R.string.appearance), stringResource(R.string.settings_personalize), s.animationsEnabled) {
                listOf(ThemeMode.SYSTEM to stringResource(R.string.theme_system), ThemeMode.LIGHT to stringResource(R.string.theme_light), ThemeMode.DARK to stringResource(R.string.theme_dark), ThemeMode.AMOLED to stringResource(R.string.theme_amoled)).forEach { (mode, label) ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.RadioButton) { vm.setTheme(mode) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(s.themeMode == mode, onClick = { vm.setTheme(mode) }); Text(label)
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text(stringResource(R.string.settings_color_themes), fontWeight = FontWeight.SemiBold)
                Column(Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ThemePresets.chunked(4).forEach { rowItems ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            rowItems.forEach { preset ->
                                ThemeSwatch(preset, s.themeId == preset.id, s.accentColor, Modifier.weight(1f)) { vm.setThemeId(preset.id) }
                            }
                            repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                if (s.themeId == "classic") {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Text(stringResource(R.string.settings_accent_classic), fontWeight = FontWeight.SemiBold)
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        AccentChoices.forEach { argb ->
                            Box(Modifier.size(32.dp).clip(CircleShape).background(Color(argb.toInt())).clickable { vm.setAccent(argb) }, contentAlignment = Alignment.Center) {
                                if (s.accentColor == argb) Text("✓", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                SettingSwitch(stringResource(R.string.settings_ui_animations), stringResource(R.string.settings_ui_animations_desc), s.animationsEnabled, vm::setAnimations)
            }
            SettingsCard(stringResource(R.string.build_environment), stringResource(R.string.settings_build_engine_subtitle), s.animationsEnabled) {
                val totalGb = vm.totalRamMb / 1024f
                InfoPanel(stringResource(R.string.settings_device_memory), stringResource(R.string.settings_total_ram_fmt, "%.1f".format(totalGb)), stringResource(R.string.settings_ram_explanation))
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.settings_gradle_memory_limit), fontWeight = FontWeight.SemiBold)
                Text("${s.gradleHeapMb} MB", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Slider(value = heapDraft, onValueChange = { heapDraft = (it / 256f).roundToInt() * 256f }, onValueChangeFinished = { vm.setGradleHeap(heapDraft.toInt()) }, valueRange = 1024f..4096f, steps = 11)
                Text(stringResource(R.string.settings_gradle_memory_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { vm.setGradleHeap(vm.recommendedHeapMb) }) { Text(stringResource(R.string.settings_recommended_for_device_fmt, vm.recommendedHeapMb)) }
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Text(stringResource(R.string.settings_gradle_workers_fmt, s.gradleWorkers), fontWeight = FontWeight.SemiBold)
                Slider(value = workersDraft, onValueChange = { workersDraft = it.roundToInt().toFloat() }, onValueChangeFinished = { vm.setGradleWorkers(workersDraft.toInt()) }, valueRange = 1f..4f, steps = 2)
                Text(stringResource(R.string.settings_gradle_workers_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Text(stringResource(R.string.settings_build_timeout_fmt, s.buildTimeoutMinutes), fontWeight = FontWeight.SemiBold)
                Slider(value = timeoutDraft, onValueChange = { timeoutDraft = (it / 5f).roundToInt() * 5f }, onValueChangeFinished = { vm.setBuildTimeout(timeoutDraft.toInt()) }, valueRange = 15f..90f, steps = 14)
                SettingSwitch(stringResource(R.string.settings_detailed_logs), stringResource(R.string.settings_detailed_logs_desc), s.detailedBuildLogs, vm::setDetailedLogs)
                Text(stringResource(R.string.settings_memory_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SettingsCard(stringResource(R.string.general), stringResource(R.string.settings_general_subtitle), s.animationsEnabled) {
                SettingSwitch(stringResource(R.string.auto_save), stringResource(R.string.settings_auto_save_desc), s.autoSave, vm::setAutoSave)
                SettingSwitch(stringResource(R.string.auto_backup), stringResource(R.string.settings_auto_backup_desc), s.autoBackup, vm::setAutoBackup)
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text(stringResource(R.string.default_generator), fontWeight = FontWeight.SemiBold)
                vm.generators.forEach { g ->
                    Row(Modifier.fillMaxWidth().clickable(role = Role.RadioButton) { vm.setDefaultGenerator(g.id) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(s.defaultGeneratorId == g.id, onClick = { vm.setDefaultGenerator(g.id) }); Text(g.displayName)
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text(stringResource(R.string.language), fontWeight = FontWeight.SemiBold)
                val language = Languages.firstOrNull { it.first == s.languageTag }?.second ?: stringResource(R.string.language_system)
                val activeLanguageTag = if (s.languageTag.isBlank()) systemLanguageTag(ctx) else s.languageTag
                val activeLanguageProgress = translationProgress(activeLanguageTag)
                OutlinedButton(onClick = { languageDialog = true }, modifier = Modifier.fillMaxWidth()) { Text(language) }
                TranslationProgressBar(activeLanguageProgress)
            }
            SettingsCard(stringResource(R.string.settings_export_section), stringResource(R.string.settings_export_subtitle), s.animationsEnabled) {
                val folderName = s.exportTreeUri?.let { DocumentFile.fromTreeUri(ctx, Uri.parse(it))?.name ?: it } ?: "Download/MobileCreator"
                Text(folderName, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { folderLauncher.launch(null) }) { Text(stringResource(R.string.settings_choose_folder)) }
                    if (s.exportTreeUri != null) OutlinedButton(onClick = vm::resetExportFolder) { Text(stringResource(R.string.settings_reset_default)) }
                }
            }
            SettingsCard(stringResource(R.string.about_title), stringResource(R.string.about_subtitle), s.animationsEnabled) {
                Text(stringResource(R.string.app_name) + " · " + stringResource(R.string.version_fmt, BuildConfig.VERSION_NAME), fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.about_license), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.legal_notice), style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { licensesOpen = true }) { Text(stringResource(R.string.about_licenses_btn)) }
                    OutlinedButton(onClick = { guideOpen = true }) { Text(stringResource(R.string.guide_open)) }
                }
            }
            SettingsCard(stringResource(R.string.bug_title), stringResource(R.string.bug_subtitle), s.animationsEnabled) {
                Text(stringResource(R.string.bug_hint), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { reporting = true }) { Text(stringResource(R.string.bug_open)) }
            }
            SettingsCard(stringResource(R.string.settings_advanced_section), stringResource(R.string.settings_advanced_subtitle), s.animationsEnabled) {
                Row(Modifier.fillMaxWidth().clickable { advancedOpen = !advancedOpen }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_technical_details), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    Text(if (advancedOpen) "−" else "+", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
                }
                AnimatedVisibility(advancedOpen && s.animationsEnabled, enter = fadeIn() + slideInVertically { it / 4 }) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.settings_gradle_heap_fmt, s.gradleHeapMb))
                        Text(stringResource(R.string.settings_gradle_workers_details_fmt, s.gradleWorkers))
                        Text(stringResource(R.string.settings_metaspace_details_fmt, if (s.gradleHeapMb >= 2048) 1024 else 512))
                        Text(stringResource(R.string.settings_timeout_fmt, s.buildTimeoutMinutes))
                        Text(stringResource(R.string.settings_detailed_log_state_fmt, stringResource(if (s.detailedBuildLogs) R.string.settings_on else R.string.settings_off)))
                    }
                }
                if (advancedOpen && !s.animationsEnabled) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.settings_gradle_heap_fmt, s.gradleHeapMb))
                    Text(stringResource(R.string.settings_gradle_workers_details_fmt, s.gradleWorkers))
                    Text(stringResource(R.string.settings_metaspace_details_fmt, if (s.gradleHeapMb >= 2048) 1024 else 512))
                    Text(stringResource(R.string.settings_timeout_fmt, s.buildTimeoutMinutes))
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
    if (reporting) BugReportDialog(onClose = { reporting = false })
    if (licensesOpen) LicensesDialog { licensesOpen = false }
    if (guideOpen) GuideDialog { guideOpen = false }
    if (languageDialog) {
        AlertDialog(onDismissRequest = { languageDialog = false }, confirmButton = { TextButton(onClick = { languageDialog = false }) { Text(stringResource(R.string.action_close)) } }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                LanguageRow(
                    stringResource(R.string.language_system),
                    s.languageTag.isEmpty(),
                    translationProgress(systemLanguageTag(ctx)),
                ) { vm.setLanguage(""); languageDialog = false }
                Languages.forEach { (tag, name) ->
                    LanguageRow(name, s.languageTag == tag, translationProgress(tag)) {
                        vm.setLanguage(tag)
                        languageDialog = false
                    }
                }
            }
        })
    }
}

@Composable
private fun SettingsCard(title: String, subtitle: String, animate: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val cardModifier = if (animate) Modifier.fillMaxWidth().animateContentSize() else Modifier.fillMaxWidth()
    Card(cardModifier, shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun InfoPanel(title: String, value: String, note: String) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingSwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun LanguageRow(name: String, selected: Boolean, progress: Int, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = null)
            Text(name, Modifier.weight(1f).padding(start = 8.dp), fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            Text(stringResource(R.string.translation_progress_fmt, progress), style = MaterialTheme.typography.labelMedium,
                color = translationProgressColor(progress), fontWeight = FontWeight.SemiBold)
        }
        LinearProgressIndicator(progress = { progress / 100f },
            modifier = Modifier.fillMaxWidth().padding(start = 52.dp, end = 4.dp).height(6.dp).clip(CircleShape),
            color = translationProgressColor(progress), trackColor = MaterialTheme.colorScheme.surfaceVariant)
    }
}

@Composable
private fun TranslationProgressBar(progress: Int) {
    Text(stringResource(R.string.translation_progress_fmt, progress), modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.bodySmall, color = translationProgressColor(progress), fontWeight = FontWeight.SemiBold)
    LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
        color = translationProgressColor(progress), trackColor = MaterialTheme.colorScheme.surfaceVariant)
}

private fun translationProgressColor(progress: Int): Color = when {
    progress >= 85 -> Color(0xFF269B62)
    progress >= 60 -> Color(0xFFE0A12B)
    else -> Color(0xFFD94B4B)
}

private fun translationProgress(tag: String): Int {
    val normalized = when (tag.lowercase()) {
        "pt-pt", "pt" -> "pt-PT"
        "pt-br" -> "pt-BR"
        "zh-hans", "zh-cn", "zh-sg" -> "zh-Hans"
        "zh-hant", "zh-tw", "zh-hk", "zh-mo" -> "zh-Hant"
        "id", "in" -> "id"
        else -> tag.substringBefore('-').lowercase()
    }
    return when (normalized) {
        "en" -> 100; "tr" -> 99; "de" -> 69; "fr" -> 65; "es" -> 70
        "pt-PT" -> 69; "pt-BR" -> 68; "ru" -> 71; "zh-Hans" -> 67; "zh-Hant" -> 67
        "ja" -> 67; "ko" -> 67; "it" -> 68; "pl" -> 70; "ar" -> 67; "hi" -> 67
        "id" -> 67; "nl" -> 64; "uk" -> 71; "vi" -> 70; else -> 100
    }
}

private fun systemLanguageTag(context: Context): String {
    val locale = context.resources.configuration.locales[0]
    return when (locale.language.lowercase()) {
        "pt" -> if (locale.country.equals("BR", ignoreCase = true)) "pt-BR" else "pt-PT"
        "zh" -> if (locale.script.equals("Hant", ignoreCase = true) || locale.country.uppercase() in setOf("TW", "HK", "MO")) "zh-Hant" else "zh-Hans"
        "in", "id" -> "id"
        else -> locale.language.lowercase()
    }
}

@Composable
private fun ThemeSwatch(preset: ThemePreset, selected: Boolean, accent: Long, modifier: Modifier, onClick: () -> Unit) {
    val primary = Color((if (preset.id == "classic") accent else preset.primary).toInt())
    val tertiary = Color(preset.tertiary.toInt())
    val border = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).border(if (selected) 2.dp else 1.dp, border, RoundedCornerShape(14.dp))
            .clickable(role = Role.RadioButton, onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(primary, tertiary))), contentAlignment = Alignment.Center) {
            if (selected) Text("✓", color = Color.White, fontWeight = FontWeight.Bold)
        }
        Text(preset.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Collects a description, then opens the user's mail app with a ready report. The app itself never sends anything. */
@Composable
private fun BugReportDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    var withCrash by remember { mutableStateOf(true) }
    var withLog by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.bug_open)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.bug_hint), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(text, { text = it }, label = { Text(stringResource(R.string.bug_desc_label)) }, minLines = 4, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(withCrash, { withCrash = it })
                    Text(stringResource(R.string.bug_include_crash), style = MaterialTheme.typography.bodyMedium)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(withLog, { withLog = it })
                    Text(stringResource(R.string.bug_include_log), style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val crash = if (withCrash) app.mcreatormobile.core.CrashLog.read(java.io.File(ctx.filesDir, "last-crash.txt")) else null
                val log = if (withLog) runCatching { (ctx.applicationContext as app.mcreatormobile.MobileCreatorApp).container.buildLogFile.takeIf { it.isFile }?.readText() }.getOrNull() else null
                val body = BugReport.body(BuildConfig.VERSION_NAME, android.os.Build.VERSION.RELEASE ?: "?", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}", text, crash, log)
                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
                    putExtra(Intent.EXTRA_EMAIL, arrayOf(BugReport.EMAIL))
                    putExtra(Intent.EXTRA_SUBJECT, BugReport.subject(BuildConfig.VERSION_NAME))
                    putExtra(Intent.EXTRA_TEXT, body)
                }
                try { ctx.startActivity(intent) } catch (e: Exception) {
                    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(ctx.getString(R.string.bug_report_clip_label), body))
                    Toast.makeText(ctx, ctx.getString(R.string.bug_no_mail, BugReport.EMAIL), Toast.LENGTH_LONG).show()
                }
                onClose()
            }) { Text(stringResource(R.string.bug_send)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_cancel)) } },
    )
}


/** The licenses of the parts of the project and where the official GPL-3.0 text can be read. The texts here are short summaries. */
@Composable
private fun LicensesDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.licenses_title)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.licenses_body), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.licenses_afl_hint), style = MaterialTheme.typography.bodySmall)
        } },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_close)) } },
        dismissButton = { TextButton(onClick = {
            try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.gnu.org/licenses/gpl-3.0.html"))) } catch (e: Exception) { }
        }) { Text(stringResource(R.string.licenses_open_afl)) } },
    )
}

/** A short guide: one paragraph for each main part of the app. */
@Composable
private fun GuideDialog(onClose: () -> Unit) {
    val topics = listOf(
        R.string.guide_t1 to R.string.guide_b1, R.string.guide_t2 to R.string.guide_b2, R.string.guide_t3 to R.string.guide_b3,
        R.string.guide_t4 to R.string.guide_b4, R.string.guide_t5 to R.string.guide_b5, R.string.guide_t6 to R.string.guide_b6,
    )
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.guide_title)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            topics.forEach { (t, b) ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(t), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    Text(stringResource(b), style = MaterialTheme.typography.bodyMedium)
                }
            }
        } },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_close)) } },
    )
}
