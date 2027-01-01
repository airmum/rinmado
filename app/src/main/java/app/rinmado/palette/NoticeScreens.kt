package app.rinmado.palette

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.ImageView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import app.rinmado.palette.NoticeListener.Item
import app.rinmado.palette.ui.components.*
import app.rinmado.palette.ui.theme.overWallpaper
import app.rinmado.palette.ui.theme.Alpha
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private val noticeClock = DateTimeFormatter.ofPattern("HH:mm")

internal fun Item.presentation(detail: Boolean = false): NoticeData {
    val body = text().ifBlank { reason() }
    return NoticeData(identity, name(), noticeClock.format(Instant.ofEpochMilli(time()).atZone(ZoneId.systemDefault())),
        if (detail) title() else NoticeListener.preview(title()), body.replace('\n', ' '), fullText().ifBlank { reason() }, bodyHidden = reason().isNotBlank(), dismissible = clearable())
}

@Composable
private fun NoticeIcon(pkg: String) {
    val context = LocalContext.current
    val component = remember(pkg) { runCatching { context.packageManager.getLaunchIntentForPackage(pkg)?.component }.getOrNull() }
    AndroidView(factory = { ImageView(it) }, modifier = Modifier.fillMaxSize(), update = {
        if (component != null) AppIcons.bind(it, component)
        else {
            AppIcons.bind(it, null)
            it.visibility = android.view.View.VISIBLE
            it.setImageResource(android.R.drawable.sym_def_app_icon)
        }
    })
}

internal fun requestNoticeAccess(context: Context): Boolean = runCatching {
    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
}.isSuccess

@Composable
private fun touchExploration(): Boolean {
    val manager = LocalContext.current.getSystemService(AccessibilityManager::class.java)
    var enabled by remember(manager) { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { enabled = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return enabled
}

@Composable
internal fun NoticeBand(
    activity: PaletteActivity,
    onShowAll: () -> Unit,
    onDetail: () -> Unit,
    modifier: Modifier = Modifier,
    idle: Boolean = true,
    clearBackground: Boolean = false,
) {
    val vm = activity.notices
    val state by vm.state.collectAsState()
    if (state.active && state.enabled && !state.permitted) {
        var failure by remember { mutableStateOf(false) }
        Row(modifier.fillMaxWidth().height(noticeBandHeight())
            .clickable { failure = !requestNoticeAccess(activity) }.padding(horizontal = Space.xs),
            verticalAlignment = Alignment.CenterVertically) {
            Text(if (failure) "通知アクセスの設定を開けませんでした" else "通知アクセスが必要です",
                Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant).overWallpaper())
            Text("許可", style = MaterialTheme.typography.labelLarge.copy(color = MaterialTheme.colorScheme.primary).overWallpaper())
        }
        return
    }
    val data = remember(state.stripItems) { state.stripItems.map { it.presentation() } }
    NoticeStrip(data, state.strip.generation, state.strip, vm::updateStrip,
        onOpen = { shown ->
            vm.refresh(activity)
            if (vm.state.value.items.any { it.identity == shown.id }) {
                vm.select(shown.id)
                onDetail()
            } else activity.say("通知が更新されました")
        },
        onShowAll = onShowAll,
        icon = { shown -> state.items.firstOrNull { it.identity == shown.id }?.let { NoticeIcon(it.pkg()) } },
        talkBackEnabled = touchExploration(), modifier = modifier, idle = idle, screenActive = state.active,
        autoAdvance = state.autoAdvance, clearBackground = clearBackground)
}

private fun openOriginal(activity: PaletteActivity, item: Item): Boolean {
    return openFromNotice(activity, item) {
        if (item.canOpen()) activity.launchOnce { NoticeListener.open(activity, item) }
        else runCatching {
            val intent = activity.packageManager.getLaunchIntentForPackage(item.pkg()) ?: return@runCatching false
            intent.component?.packageName == item.pkg() && NoticeListener.current(activity, item) != null &&
                activity.launch(intent)
        }.getOrDefault(false)
    }
}

internal fun openFromNotice(context: Context, item: Item, launch: () -> Boolean): Boolean {
    if (NoticeListener.current(context, item) == null || !launch()) return false
    // A successful auto-cancelling launch can remove the notification immediately.
    // Recheck policy, not its availability, and never turn a launch into a retry on storage failure.
    val prefs = context.getSharedPreferences("rinmado", 0)
    if (prefs.getBoolean(NoticeLearning.ENABLED, false) && NoticeListener.ready(context)) {
        runCatching { NoticeLearning.record(prefs, item) }
    }
    return true
}

private fun warning(message: String) = InlineMessageData(System.nanoTime().toString(), message, InlineMessageKind.Warning)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NoticeSheet(
    activity: PaletteActivity, boardLeft: Boolean, onDismiss: () -> Unit, onSettings: () -> Unit,
) {
    val vm = activity.notices
    val state by vm.state.collectAsState()
    DisposableEffect(vm) { onDispose { vm.clearDrafts() } }
    var filter by remember(state.active, state.enabled, state.permitted) {
        mutableStateOf<Pair<String, String>?>(null)
    }
    var pending by remember(state.active, state.enabled, state.permitted, state.items.isEmpty(), filter) {
        mutableStateOf<Set<Any>?>(null)
    }
    var message by remember { mutableStateOf<InlineMessageData?>(null) }
    val packages = state.items.distinctBy { it.pkg() }
    val packageCounts = remember(state.items) { state.items.groupingBy { it.pkg() }.eachCount() }
    val chosen = filter?.first
    val shown = state.filtered(chosen)
    // A token survives reordering, but changes whenever Item.equals changes, even for
    // the same OS key and post time. The confirmation never retains old message text.
    val tokens = shown.filter { it.clearable() }.associateWith { item ->
        key(item.identity) { remember(item) { Any() } }
    }
    val targets = tokens.values.toSet()
    pending?.let { ids ->
        val scope = filter?.second ?: "すべてのアプリ"
        SettingsConfirm("通知を消去", "$scope の選択時の通知 ${ids.size} 件を消去します。後から届いた通知は残ります。",
            "消去", { pending = null }) {
            val fixed = vm.state.value.filtered(chosen).filter { tokens[it]?.let(ids::contains) == true }
            if (vm.dismiss(fixed) == 0) message = warning("対象の通知がないか、消去できませんでした")
        }
    }
    val area = windowArea()
    val split = area.width >= Size.wide && area.height >= Size.compactHeight &&
        activity.prefs.getBoolean("pair", true)
    RinmadoBottomSheet(rememberModalBottomSheetState(), onDismiss, isTwoPane = split, boardLeft = boardLeft) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.m), verticalAlignment = Alignment.CenterVertically) {
            Text("通知　${shown.size}件", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = onSettings) { Text("設定") }
            IconButton(onClick = onDismiss, modifier = Modifier.size(Size.touch)) {
                Text("×", Modifier.semantics { contentDescription = "通知一覧を閉じる" })
            }
        }
        InlineMessage(message, { message = null })
        if (packages.size > 1 || chosen != null) {
            LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = Space.s),
                horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                item { FilterChip(selected = chosen == null, onClick = { filter = null }, label = { Text("すべて") }) }
                if (chosen != null && shown.isEmpty()) item {
                    FilterChip(selected = true, onClick = { filter = null },
                        label = { Text("${filter?.second}　0件") })
                }
                items(packages, key = { it.pkg() }) { item ->
                    FilterChip(selected = item.pkg() == chosen, onClick = { filter = item.pkg() to item.name() },
                        label = { Text("${item.name()} ${packageCounts[item.pkg()]}件") })
                }
            }
        }
        LazyColumn(Modifier.fillMaxWidth().imePadding(), verticalArrangement = Arrangement.spacedBy(Space.xs),
            contentPadding = PaddingValues(horizontal = Space.s, vertical = Space.xs)) {
            if (shown.isEmpty()) item {
                Text(when {
                    !state.enabled -> "ホームの通知は非表示です"
                    !state.permitted -> "Androidの通知アクセスが必要です"
                    else -> "現在、届いている通知はありません"
                }, Modifier.padding(Space.m), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(shown, key = { it.identity }) { item ->
                var expanded by remember(item.identity) { mutableStateOf(false) }
                var card by remember(item) { mutableStateOf(NoticeCardState(expanded = expanded)) }
                NoticeCard(item.presentation(), card, {
                    card = it(card)
                    expanded = card.expanded
                }, onOpen = {
                    if (openOriginal(activity, item)) onDismiss() else {
                        message = warning("通知を開けませんでした")
                        vm.refresh(activity)
                    }
                }, onDismiss = {
                    // OS revalidation and cancellation happen at the confirmed gesture,
                    // even if the sheet closes before a visual transition can finish.
                    if (vm.dismiss(listOf(item)) == 0) message = warning("消去できませんでした")
                    card = NoticeCardState(expanded = expanded)
                }, icon = { NoticeIcon(item.pkg()) }, onSettings = onSettings,
                    modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null,
                        placementSpec = app.rinmado.palette.ui.theme.dragSpring()),
                    actions = { NoticeActions(activity, item) {} })
            }
            if (targets.isNotEmpty()) item {
                key(targets) {
                    TextButton(onClick = { pending = targets }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (chosen == null) "すべて消去" else "このアプリの通知をすべて消去",
                            color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
internal fun NoticePage(
    activity: PaletteActivity, onBack: () -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier,
    background: (@Composable () -> Unit)? = null,
) {
    val vm = activity.notices
    val state by vm.state.collectAsState()
    DisposableEffect(vm) { onDispose { vm.clearDrafts() } }
    val item = state.items.firstOrNull { it.identity == state.detailId }
    var message by remember { mutableStateOf<InlineMessageData?>(null) }
    val area = windowArea()
    val paired = pairedHome(area, activity.prefs.getBoolean("pair", true))
    val inputOnRight = activity.prefs.getBoolean("boardLeft", true)
    Box(Modifier.fillMaxSize()) {
        if (background != null) {
            Box(Modifier.matchParentSize().clearAndSetSemantics { hideFromAccessibility() }) { background() }
            Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = Alpha.scrim))
                .clickable(interactionSource = null, indication = null, onClickLabel = "通知の詳細を閉じる", onClick = onBack))
        }
        BoxWithConstraints(Modifier.matchParentSize().safeDrawingPadding()) {
            val width = if (paired) maxWidth - companionPaneWidth(maxWidth) else maxWidth
            Column(Modifier.align(if (!paired || inputOnRight) Alignment.BottomEnd else Alignment.BottomStart)
                .width(width).heightIn(max = maxHeight).verticalScroll(rememberScrollState()).padding(Space.m),
                verticalArrangement = Arrangement.Bottom) {
                InlineMessage(message, { message = null })
                // A repost has the same package and OS key, but may target a different conversation.
                if (item == null && state.items.any { it.identity.substringAfter(':') == state.detailId?.substringAfter(':') }) {
                    Text("通知が更新されました。ホームから選び直してください。", style = MaterialTheme.typography.bodyLarge)
                    TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("ホームに戻る") }
                    return@Column
                }
                val data = item?.presentation(detail = true) ?: NoticeData("", "通知", "", "", "", "", dismissible = false)
                NoticeDetail(data, ended = item == null, onSettings = onSettings, onOpenApp = {
                    if (item != null && openOriginal(activity, item)) onBack() else {
                        message = warning("通知を開けませんでした")
                        vm.refresh(activity)
                    }
                }, onDismiss = {
                    if (item != null && vm.dismiss(listOf(item)) > 0) onBack()
                    else message = warning("消去できませんでした")
                }, onClose = onBack, icon = { if (item != null) NoticeIcon(item.pkg()) },
                    modifier = modifier, actions = { if (item != null) NoticeActions(activity, item, onBack) })
            }
        }
    }
}

internal fun snoozeMillis(index: Int, now: ZonedDateTime): Long {
    val target = when (index) {
        0 -> now.plusMinutes(15)
        1 -> now.plusHours(1)
        2 -> now.toLocalDate().atTime(19, 0).atZone(now.zone)
        3 -> now.toLocalDate().plusDays(1).atTime(8, 0).atZone(now.zone)
        else -> return 0
    }
    return Duration.between(now, target).toMillis().coerceAtLeast(0)
}

@Composable
private fun NoticeActions(activity: PaletteActivity, item: Item, afterSnooze: () -> Unit) {
    var dialog by remember(item) { mutableStateOf(false) }
    var message by remember(item) { mutableStateOf<InlineMessageData?>(null) }
    if (item.canReply()) {
        // Keep even the text field's internal editing state out of Activity and lazy-list saved state.
        CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
            val draft = activity.notices.draft(item)
            val focus = LocalFocusManager.current
            OutlinedTextField(value = draft, onValueChange = { activity.notices.editDraft(item, it) }, modifier = Modifier.fillMaxWidth(),
                maxLines = 4, label = { Text("返信") }, trailingIcon = {
                    TextButton(enabled = draft.isNotBlank(), onClick = {
                        val sent = NoticeListener.reply(activity, item, draft)
                        if (sent) {
                            activity.notices.editDraft(item, "")
                            focus.clearFocus()
                        }
                        message = if (sent) InlineMessageData(System.nanoTime().toString(), "送信しました")
                            else warning("送れませんでした")
                        activity.notices.refresh(activity)
                    }) { Text("送信") }
                })
        }
    }
    InlineMessage(message, { message = null })
    if (item.clearable()) {
        TextButton(onClick = { dialog = true }, modifier = Modifier.fillMaxWidth()) { Text("あとで") }
    }
    if (dialog) {
        var choice by remember { mutableStateOf(setOf("0")) }
        val now = ZonedDateTime.now()
        val options = listOf("15分後", "1時間後", "今夜 19:00", "明日 8:00").mapIndexed { index, text ->
            ChoiceOption(index.toString(), text, enabled = snoozeMillis(index, now) > 0)
        }
        ChoiceDialog("あとで通知", options, choice, ChoiceMode.Single, { choice = it }, onConfirm = {
            dialog = false
            val duration = snoozeMillis(choice.single().toInt(), ZonedDateTime.now())
            if (NoticeListener.snooze(activity, item, duration)) afterSnooze()
            else message = warning("通知を延期できませんでした")
            activity.notices.refresh(activity)
        }, onDismissRequest = { dialog = false })
    }
}
