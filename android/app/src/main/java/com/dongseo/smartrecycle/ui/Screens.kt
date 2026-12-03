package com.dongseo.smartrecycle.ui

import androidx.compose.ui.graphics.luminance
import com.dongseo.smartrecycle.data.AppStyle
import android.app.Activity
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.material3.SuggestionChip
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.dongseo.smartrecycle.data.ApiClient
import com.dongseo.smartrecycle.data.ServerCheck
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import com.dongseo.smartrecycle.data.HistoryEntry
import com.dongseo.smartrecycle.data.ThemeMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.dongseo.smartrecycle.BuildConfig
import com.dongseo.smartrecycle.ml.ImageUtils
import kotlinx.coroutines.launch

/** 재질별로 어떤 물건이 포함되는지 안내 (분리배출.kr 기준). 순서 = 화면 표시 순서 */
private val MATERIAL_HINTS = linkedMapOf(
    "종이" to "신문, 책, 택배상자, 종이컵, 우유팩·두유팩",
    "투명PET" to "무색 투명한 생수병·음료병만",
    "플라스틱" to "유색 페트병, 플라스틱 용기·뚜껑",
    "스티로폼" to "컵라면 용기, 스티로폼 트레이, 아이스박스, 완충재",
    "비닐" to "과자봉지, 라면 봉지, 사탕 포장지, 비닐봉지, 랩, 에어캡",
    "캔·고철" to "음료캔, 통조림캔, 부탄가스, 냄비, 프라이팬",
    "유리병" to "음료병, 소주·맥주병, 유리 용기 (깨진 유리는 '깨짐' 선택)",
    "일반" to "휴지, 영수증, 도자기, 오염이 심한 것 (종량제봉투)",
    "전자제품" to "마우스, 이어폰, 충전기, 리모컨, 드라이어, 가전제품 (전용수거함)",
    "전지" to "보조배터리, 건전지, 충전지 (전지 수거함, 화재 주의)",
)

/** 사진 판독 모델에는 없지만 직접 입력·안내에서 쓰는 특수 품목. 서버 main.py의 special_kind와 이름을 맞춤 */
val SPECIAL_LABELS = listOf("전자제품", "전지")

/** 직접 입력에서 고를 수 있는 재질: 모델 라벨 + (7분류 모델이어도) 스티로폼 + 특수 품목. 순서는 MATERIAL_HINTS를 따름 */
fun manualLabels(modelLabels: List<String>): List<String> {
    val wanted = (modelLabels + "스티로폼" + SPECIAL_LABELS).toSet()
    return MATERIAL_HINTS.keys.filter { it in wanted } + modelLabels.filter { it !in MATERIAL_HINTS }
}

private const val MAX_CONTENT_WIDTH = 600 // 태블릿에서 내용이 지나치게 넓어지지 않도록

/** 태블릿·가로 화면에서도 내용 폭을 600dp로 제한하고 가운데 정렬 */
@Composable
private fun CenteredColumn(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.fillMaxHeight().widthIn(max = MAX_CONTENT_WIDTH.dp).fillMaxWidth(),
            content = content,
        )
    }
}

/** 카메라 촬영. 촬영 중 화면 회전·메모리 회수로 화면이 다시 만들어져도 사진 경로를 잃지 않도록 rememberSaveable 사용 */
@Composable
private fun rememberCameraCapture(onImage: (Uri) -> Unit): () -> Unit {
    val context = LocalContext.current
    var captureUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) captureUri?.let(onImage)
    }
    return {
        val uri = ImageUtils.newCaptureUri(context)
        captureUri = uri
        launcher.launch(uri)
    }
}

// ───────────────────────── 홈 (위: A안 / 아래 버튼: B안) ─────────────────────────
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    region: String,
    regions: List<String>,
    onRegion: (String) -> Unit,
    onImage: (Uri) -> Unit,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeMode: (ThemeMode) -> Unit = {},
    recent: List<HistoryEntry> = emptyList(),
    loadPhoto: suspend (String) -> Bitmap? = { null },
    onOpenEntry: (HistoryEntry) -> Unit = {},
    onHistory: () -> Unit = {},
    onSettings: () -> Unit = {},
    labels: List<String> = MATERIAL_HINTS.keys.filter { it !in SPECIAL_LABELS },
    onSearch: () -> Unit = {},
) {
    val capture = rememberCameraCapture(onImage)
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(onImage)
    }

    CenteredColumn {
        // 위쪽: 지역 · 제목 · 설명 (내용이 길거나 가로 화면이면 이 부분만 스크롤)
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(top = 16.dp, bottom = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RegionPicker(region, regions, onRegion)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onHistory) {
                    Icon(Icons.Filled.History, "검색 기록", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onSettings) {
                    Icon(Icons.Filled.Settings, "설정", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "버릴 물건이\n있으신가요?",
                style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "사진 한 장이면 재질과 버리는 법을 알려 드려요.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(24.dp))
            // 재질을 이미 알 때: 사진 없이 이름으로 바로 찾기 (누르면 검색 화면 + 최근 검색어)
            SearchEntry(onSearch)

            Spacer(Modifier.height(32.dp))
            Text(
                "구분하는 재질",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            // 사진 판독 모델이 구분하는 7가지 재질
            // 지금 앱에 들어 있는 모델이 실제로 구분하는 재질만 (labels.txt 기준: 7분류 또는 8분류)
            MaterialLegend(labels.filter { it !in SPECIAL_LABELS })
            Spacer(Modifier.height(20.dp))
            Text(
                "따로 안내하는 품목",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            // 전자제품·전지는 재질이 아니라 AI가 알아낸 품목명으로 구분해 전용 수거함으로 안내
            MaterialLegend(SPECIAL_LABELS)

            if (BuildConfig.USE_MOCK_SERVER) {
                Spacer(Modifier.height(20.dp))
                Text(
                    "시연용 Mock 모드: 실제 서버 없이 예시 결과를 보여 줍니다",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 아래쪽: 엄지가 닿는 곳에 주 동작 (B안의 덜 둥근 버튼)
        Column(Modifier.padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 20.dp)) {
            Button(
                onClick = capture,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Icon(Icons.Filled.CameraAlt, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("사진 촬영", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("갤러리에서 선택", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun RegionPicker(region: String, regions: List<String>, onRegion: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .clip(MaterialTheme.shapes.small)
                .clickable(onClickLabel = "거주 지역 변경") { expanded = true }
                .heightIn(min = 48.dp)
                .padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.LocationOn, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.secondary)
            Spacer(Modifier.width(4.dp))
            Text(region, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
            Icon(Icons.Filled.ArrowDropDown, null, tint = MaterialTheme.colorScheme.secondary)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            regions.forEach { r ->
                DropdownMenuItem(text = { Text(r) }, onClick = { onRegion(r); expanded = false })
            }
        }
    }
}

/** '다른 물건 찍기': 카메라 / 갤러리 선택 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhotoSourceSheet(onDismiss: () -> Unit, onCamera: () -> Unit, onGallery: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                "사진을 어떻게 가져올까요?",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp).semantics { heading() },
            )
            SourceRow(Icons.Filled.CameraAlt, "카메라로 촬영", "지금 바로 찍기", onCamera)
            SourceRow(Icons.Filled.PhotoLibrary, "갤러리에서 선택", "찍어 둔 사진 고르기", onGallery)
        }
    }
}

@Composable
private fun SourceRow(icon: ImageVector, title: String, desc: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ───────────────────────── 설정 ─────────────────────────
@Composable
fun SettingsScreen(
    serverUrl: String,
    themeMode: ThemeMode,
    onThemeMode: (ThemeMode) -> Unit,
    appStyle: AppStyle = AppStyle.OCEAN,
    onAppStyle: (AppStyle) -> Unit = {},
    onSaveServer: (String) -> Boolean,
    onResetServer: () -> Unit,
    onCheckServer: suspend (String) -> ServerCheck,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    var input by rememberSaveable(serverUrl) { mutableStateOf(serverUrl.removeSuffix("/")) }
    var checking by remember { mutableStateOf(false) }
    var check by remember(serverUrl) { mutableStateOf<ServerCheck?>(null) }
    var formatError by remember { mutableStateOf(false) }
    val changed = ApiClient.normalize(input) != serverUrl

    CenteredColumn {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "처음으로") }
            Text("설정", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        }
        Column(
            Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
        ) {
            // ── 서버 주소
            Spacer(Modifier.height(8.dp))
            Text("서버 주소", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(4.dp))
            Text(
                "판독·안내를 처리하는 PC 서버의 주소예요. 휴대폰과 PC를 같은 와이파이에 연결하고, PC에서 ipconfig로 확인한 IPv4 주소를 넣어 주세요.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = input,
                onValueChange = { input = it; check = null; formatError = false },
                label = { Text("주소") },
                placeholder = { Text("192.168.0.15:18080") },
                singleLine = true,
                isError = formatError,
                supportingText = {
                    Text(if (formatError) "주소 형식을 확인해 주세요. 예: 192.168.0.15:18080" else "에뮬레이터에서 PC 서버를 쓸 때는 10.0.2.2:18080")
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        checking = true
                        check = null
                        scope.launch { check = onCheckServer(input); checking = false }
                    },
                    enabled = !checking,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                ) {
                    if (checking) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("연결 확인", style = MaterialTheme.typography.labelLarge)
                }
                Button(
                    onClick = { formatError = !onSaveServer(input) },
                    enabled = changed,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                ) { Text("저장", style = MaterialTheme.typography.labelLarge) }
            }
            AnimatedVisibility(visible = check != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                val c = check
                if (c != null) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 12.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            if (c.ok) Icons.Filled.CheckCircle else Icons.Filled.Warning, null,
                            Modifier.size(18.dp),
                            tint = if (c.ok) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            c.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (c.ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "지금 사용 중: ${serverUrl.removeSuffix("/")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            TextButton(onClick = onResetServer, contentPadding = PaddingValues(horizontal = 0.dp), modifier = Modifier.heightIn(min = 48.dp)) {
                Text("기본 주소로 되돌리기 (${BuildConfig.BASE_URL.removeSuffix("/")})", style = MaterialTheme.typography.labelLarge)
            }
            if (BuildConfig.USE_MOCK_SERVER) {
                Text(
                    "지금은 Mock 모드라 서버 없이 예시 결과를 보여 줘요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(20.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(20.dp))

            // ── 테마 (색 + 글꼴)
            Text("테마", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(10.dp))
            val darkNow = MaterialTheme.colorScheme.surface.luminance() < 0.5f
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppStyle.entries.forEach { st -> StyleOption(st, selected = appStyle == st, dark = darkNow) { onAppStyle(st) } }
            }
            Spacer(Modifier.height(28.dp))

            // ── 화면 모드
            Text("화면 모드", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(6.dp))
            ThemeMode.entries.forEach { m ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .selectable(selected = themeMode == m, role = Role.RadioButton, onClick = { onThemeMode(m) })
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = themeMode == m, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Icon(
                        when (m) {
                            ThemeMode.LIGHT -> Icons.Filled.LightMode
                            ThemeMode.DARK -> Icons.Filled.DarkMode
                            ThemeMode.SYSTEM -> Icons.Filled.BrightnessMedium
                        },
                        null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(m.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

// ───────────────────────── 검색 기록 ─────────────────────────
@Composable
fun HistoryScreen(
    entries: List<HistoryEntry>,
    loadPhoto: suspend (String) -> Bitmap?,
    onOpen: (HistoryEntry) -> Unit,
    onDelete: (String) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var confirmClear by remember { mutableStateOf(false) }
    CenteredColumn {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "처음으로") }
            Text("검색 기록", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
            if (entries.isNotEmpty()) {
                TextButton(onClick = { confirmClear = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("전체 삭제") }
            }
        }
        if (entries.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Filled.History, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.outline)
                Spacer(Modifier.height(12.dp))
                Text("아직 검색 기록이 없어요", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "사진을 판독하거나 이름으로 찾으면 결과가 여기에 쌓여요.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Text(
                "이 휴대폰에만 저장되며, 최근 50건까지 보관해요.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp),
            )
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 24.dp, vertical = 4.dp)) {
                items(entries, key = { it.id }) { e ->
                    HistoryRow(e, loadPhoto, onClick = { onOpen(e) }, onDelete = { onDelete(e.id) }, modifier = Modifier.animateItem())
                }
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("검색 기록을 모두 지울까요?") },
            text = { Text("지운 기록은 되돌릴 수 없어요. 학습 데이터로 저장된 사진은 서버에 그대로 남아요.") },
            confirmButton = { TextButton(onClick = { onClear(); confirmClear = false }) { Text("모두 지우기") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("취소") } },
        )
    }
}

private val HISTORY_TIME = SimpleDateFormat("M월 d일 a h:mm", Locale.KOREA)

@Composable
private fun HistoryRow(
    e: HistoryEntry,
    loadPhoto: suspend (String) -> Bitmap?,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var photo by remember(e.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(e.id) { if (!e.isSearch) photo = loadPhoto(e.id) }  // 이름 검색 기록은 사진 없음
    val tone = materialTone(e.material)
    Row(
        modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClickLabel = "결과 다시 보기", onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(52.dp).clip(MaterialTheme.shapes.medium)
                .background(if (e.isSearch) tone.container else MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (e.isSearch) {
                Icon(Icons.Filled.Search, null, Modifier.size(24.dp), tint = tone.ink)
            } else {
                photo?.let {
                    Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(e.query ?: e.item ?: displayName(e.material), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(tone.strong))
                Spacer(Modifier.width(5.dp))
                Text(
                    (if (e.isSearch) "이름 검색  ·  " else "") + e.material + "  ·  " + HISTORY_TIME.format(Date(e.time)) +
                        if (e.confirmed) "  ·  확인함" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.Delete, "이 기록 삭제", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ───────────────────────── 분석 중 ─────────────────────────
@Composable
fun LoadingScreen(bitmap: Bitmap?, onCancel: () -> Unit) {
    BackHandler(onBack = onCancel) // 뒤로가기 = 분석 취소 (앱 종료 아님)
    val line = MaterialTheme.colorScheme.secondary
    // 위치 값(State)을 그리기 단계에서만 읽어, 매 프레임 화면 전체를 다시 구성하지 않음
    val scan = rememberInfiniteTransition(label = "scan").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "scanLine",
    )

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .widthIn(max = MAX_CONTENT_WIDTH.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (bitmap != null) {
                PhotoPreview(
                    bitmap,
                    height = 280.dp,
                    modifier = Modifier.drawWithContent {
                        drawContent()
                        val y = size.height * scan.value
                        val band = 56.dp.toPx()
                        drawRect(
                            brush = Brush.verticalGradient(listOf(Color.Transparent, line.copy(alpha = 0.35f)), startY = y - band, endY = y),
                            topLeft = Offset(0f, y - band),
                            size = Size(size.width, band),
                        )
                        drawLine(line, Offset(0f, y), Offset(size.width, y), strokeWidth = 2.dp.toPx())
                    },
                )
                Spacer(Modifier.height(28.dp))
            }
            Text(
                "사진을 확인하고 있어요",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "AI가 한 번 더 확인하면 최대 20초 정도 걸릴 수 있어요.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            LinearProgressIndicator(
                Modifier.fillMaxWidth(0.6f),
                color = MaterialTheme.colorScheme.secondary,
                trackColor = MaterialTheme.colorScheme.primaryContainer,
            )
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) { Text("취소") }
        }
    }
}

// ───────────────────────── 결과 (한 장 카드 3장) ─────────────────────────
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ResultScreen(
    state: UiState.Result,
    labels: List<String>,
    onBack: () -> Unit,
    onImage: (Uri) -> Unit,
    onReanalyze: () -> Unit,
    onConfirm: () -> Unit,
    onManual: (label: String, contaminated: Boolean?, broken: Boolean, item: String) -> Unit,
    initialPage: Int = 0, // 미리보기·화면 캡처 테스트용
) {
    BackHandler(onBack = onBack)
    LightSystemBarIcons(light = false) // 짙은 바탕 위 상태바 아이콘은 밝게

    val g = state.guide
    val stage = stageColors()
    var showManual by rememberSaveable { mutableStateOf(false) }
    // 모델 결과 → '아니에요'는 AI 재확인 / AI 결과·직접 입력 결과 → '아니에요'는 직접 입력
    // LLM 재확인이 실패했으면 '다시 확인'을 먼저 권함
    val askManual = (g.usedLlm == true && g.llmFailed != true) || g.manual == true
    val uncertain = g.status == "uncertain" || g.status == "error"
    val capture = rememberCameraCapture(onImage)
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(onImage) }
    var showSourcePicker by rememberSaveable { mutableStateOf(false) }
    val pages = 2
    val pager = rememberPagerState(initialPage = initialPage, pageCount = { pages })
    val scope = rememberCoroutineScope()

    Box(Modifier.fillMaxSize().background(stage.ground), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.fillMaxHeight().widthIn(max = MAX_CONTENT_WIDTH.dp).fillMaxWidth()) {
            // 상단: 처음으로 · 현재 장
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = onBack,
                    colors = ButtonDefaults.textButtonColors(contentColor = stage.hint),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (state.fromHistory) "검색 기록" else "처음으로", style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "${pager.currentPage + 1} / $pages",
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = stage.hint,
                    modifier = Modifier.semantics { contentDescription = "${pages}장 중 ${pager.currentPage + 1}번째" },
                )
            }

            HorizontalPager(
                state = pager,
                contentPadding = PaddingValues(horizontal = 20.dp),
                pageSpacing = 12.dp,
                verticalAlignment = Alignment.Top,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { page ->
                // 카드는 내용 높이만큼만 (길면 카드 안에서 스크롤). 사진 높이는 사용 가능한 높이에 맞춰 조절
                BoxWithConstraints(Modifier.fillMaxSize()) {
                val area = this@BoxWithConstraints.maxHeight // 카드가 쓸 수 있는 높이 → 사진 크기 계산에 사용
                Surface(
                    color = stage.card,
                    contentColor = stage.onCard,
                    shape = MaterialTheme.shapes.extraLarge,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    when (page) {
                        0 -> AnswerPage(state, uncertain, stage, area, onShowSteps = { scope.launch { pager.animateScrollToPage(1) } })
                        else -> GuidePage(state, stage)
                    }
                }
                }
            }

            PageDots(current = pager.currentPage, count = pages, stage = stage)

            VerificationBar(
                saved = state.saved,
                saving = state.saving,
                uncertain = uncertain,
                askManual = askManual,
                stage = stage,
                onConfirm = onConfirm,
                onReject = { if (askManual) showManual = true else onReanalyze() },
                onManual = { showManual = true },
                onAnother = { showSourcePicker = true },
            )
        }
    }

    if (showSourcePicker) {
        PhotoSourceSheet(
            onDismiss = { showSourcePicker = false },
            onCamera = { showSourcePicker = false; capture() },
            onGallery = {
                showSourcePicker = false
                pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
        )
    }

    if (showManual) {
        ManualInputSheet(
            labels = manualLabels(labels),
            initialLabel = g.finalLabel ?: state.local.label,
            onDismiss = { showManual = false },
            onSubmit = { label, contam, broken, item -> onManual(label, contam, broken, item); showManual = false },
        )
    }
}

private fun provenance(g: com.dongseo.smartrecycle.data.GuideResponse): String = when {
    g.manual == true -> "직접 입력한 정보로 찾았어요"
    g.llmFailed == true -> "AI 확인에 실패해 사진 판독 결과만 보여 드려요"
    g.usedLlm == true -> "AI가 한 번 더 확인했어요"
    else -> "사진으로 바로 판독했어요"
}

/** 품목명을 모를 때 제목으로 쓸 이름 (재질명과 같은 말이 두 번 나오지 않도록) */
private fun displayName(material: String): String = if (material == "일반") "일반 쓰레기" else material

/** 공식 정보(기후에너지환경부 API)가 있으면 그것이 '버리는 방법', 없으면 지역 규정 문구 */
private fun primaryMethod(state: UiState.Result): String? = state.guide.official?.method ?: state.guide.method

/** 1장: 답 (A안) */
@Composable
private fun AnswerPage(state: UiState.Result, uncertain: Boolean, stage: StageColors, area: Dp, onShowSteps: () -> Unit) {
    val g = state.guide
    val material = g.material ?: state.local.label
    val contaminated = g.contaminated ?: state.local.contaminated
    val tone = materialTone(material)

    // 글자 영역(약 270dp × 글꼴 배율)을 먼저 확보하고 남는 높이를 사진에 줌 → 작은 화면에서도 답이 첫눈에 보임
    val textBlock = 270.dp * LocalDensity.current.fontScale
    val photoHeight = (area - textBlock).coerceIn(120.dp, 340.dp)
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(8.dp)) {
        PhotoPreview(state.bitmap, height = photoHeight, shape = RoundedCornerShape(18.dp))

        // 화면 낭독기가 재질·품목·상태를 한 문장으로 읽도록 묶음
        Column(Modifier.padding(horizontal = 10.dp).padding(top = 16.dp, bottom = 14.dp).semantics(mergeDescendants = true) {}) {
            if (uncertain) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(6.dp))
                    Text("확실하지 않아요", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(4.dp))
                Text("${g.item ?: material}일 수 있어요", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    g.message ?: "사진이 흐리거나 처음 보는 물건일 수 있어요. 아래에서 다시 확인해 주세요.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = stage.muted,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(tone.strong))
                    Spacer(Modifier.width(7.dp))
                    Text(material, style = MaterialTheme.typography.labelLarge, color = tone.strong)
                    if (contaminated != null) {
                        Text(
                            if (contaminated) "  ·  오염됨" else "  ·  깨끗함",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (contaminated) MaterialTheme.colorScheme.error else stage.muted,
                        )
                    }
                    if (g.broken == true) {
                        Text("  ·  깨짐", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(g.item ?: displayName(material), style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    provenance(g),
                    style = MaterialTheme.typography.bodySmall,
                    color = stage.muted,
                )
            }
        }

        HorizontalDivider(Modifier.padding(horizontal = 10.dp), color = stage.divider)

        Column(Modifier.padding(horizontal = 10.dp).padding(top = 14.dp, bottom = 4.dp)) {
            Text(
                "버리는 방법",
                style = MaterialTheme.typography.labelMedium,
                color = stage.muted,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(4.dp))
            Text(
                primaryMethod(state) ?: "버리는 방법을 찾지 못했어요. 관할 구청에 확인해 주세요.",
                style = MaterialTheme.typography.bodyLarge,
            )
            g.official?.let { o ->
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Verified, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "공식 정보" + (o.source?.let { " · $it" } ?: ""),
                        style = MaterialTheme.typography.labelSmall,
                        color = stage.muted,
                    )
                }
            }
            TextButton(
                onClick = onShowSteps,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.secondary),
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("버리는 순서 보기", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(16.dp))
            }
        }
    }
}

/** 2장: 버리는 방법(C안 단계 표시) · 지역 규정 기준 · 판독 정보(요약 → 상세 보기) · 근거 규정 */
@Composable
private fun GuidePage(state: UiState.Result, stage: StageColors) {
    val g = state.guide
    val l = state.local
    val material = g.material ?: l.label
    val pre = g.preSteps.orEmpty()
    val finalStep = primaryMethod(state) ?: "$material 수거함에 넣습니다"
    val steps = pre + finalStep
    val accent = MaterialTheme.colorScheme.secondary
    val onAccent = MaterialTheme.colorScheme.onSecondary
    val th = (BuildConfig.CONF_THRESHOLD * 100).toInt()
    var showDetail by rememberSaveable { mutableStateOf(false) }
    val chevron by animateFloatAsState(if (showDetail) 180f else 0f, tween(220), label = "chevron")

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(22.dp)) {
        // ── 버리는 방법
        Text("버리는 방법", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        if (pre.isEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text("따로 준비할 것은 없어요.", style = MaterialTheme.typography.bodyMedium, color = stage.muted)
        }
        Spacer(Modifier.height(18.dp))
        steps.forEachIndexed { i, text ->
            StepRow(n = i + 1, text = text, last = i == steps.lastIndex, accent = accent, onAccent = onAccent, line = stage.divider)
        }
        g.official?.source?.let {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Verified, null, Modifier.size(14.dp), tint = accent)
                Spacer(Modifier.width(4.dp))
                Text("공식 정보 · $it", style = MaterialTheme.typography.labelSmall, color = stage.muted)
            }
        }

        // ── 지역 규정 기준 (공식 정보와 문구가 다를 때만)
        val local = g.method
        val official = g.official?.method
        if (official != null && local != null && local != official) {
            Spacer(Modifier.height(16.dp))
            Surface(color = stage.divider.copy(alpha = 0.6f), shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text("지역 규정 기준", style = MaterialTheme.typography.labelMedium, color = stage.muted)
                    Spacer(Modifier.height(2.dp))
                    Text(local, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        SectionGap(stage)

        // ── 판독 정보: 요약 한 줄 + 상세 보기
        Text("판독 정보", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(6.dp))
        Text(
            provenance(g) + " · 확신도 ${"%.0f".format(l.confidence * 100)}% · ${"%.1f".format(state.totalMs / 1000.0)}초",
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(
            onClick = { showDetail = !showDetail },
            colors = ButtonDefaults.textButtonColors(contentColor = accent),
            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp),
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text(if (showDetail) "간단히 보기" else "상세 보기", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(2.dp))
            Icon(Icons.Filled.ExpandMore, null, Modifier.size(18.dp).graphicsLayer { rotationZ = chevron })
        }
        AnimatedVisibility(
            visible = showDetail,
            enter = expandVertically(tween(260, easing = EaseOutQuart)) + fadeIn(tween(200, delayMillis = 60)),
            exit = shrinkVertically(tween(220, easing = EaseOutQuart)) + fadeOut(tween(120)),
        ) {
            Column(Modifier.padding(top = 4.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                InfoRow("1차 판독", "온디바이스 모델 · ${l.label} ${"%.1f".format(l.confidence * 100)}%" + if (l.isMock) " (Mock)" else "", stage)
                InfoRow(
                    "AI 재확인",
                    when {
                        g.manual == true -> "직접 입력 → 공식 정보·규정 검색"
                        g.llmFailed == true -> "시도했지만 실패 (서버 창의 reclassify error 확인)"
                        g.forced == true -> "예 (사용자 요청, LLM)"
                        g.usedLlm == true -> "예 (LLM 재판단)"
                        else -> "아니오 (확신도 $th% 이상)"
                    },
                    stage,
                )
                InfoRow("판단 기준", "확신도 $th% 미만이면 LLM이 다시 확인" + if (BuildConfig.USE_TTA) " · 좌우 반전 평균(TTA)" else "", stage)
                InfoRow("처리 시간", "모델 ${l.inferenceMs}ms · 전체 ${state.totalMs}ms" + (g.serverMs?.let { " · 서버 ${it}ms" } ?: ""), stage)
            }
        }

        SectionGap(stage)

        // ── 근거 규정
        Text("근거 규정", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(6.dp))
        val sources = g.sources.orEmpty().ifEmpty { listOf("지역 분리배출 규정") }
        sources.forEach {
            Text(it, style = MaterialTheme.typography.bodySmall, color = stage.muted, modifier = Modifier.padding(bottom = 3.dp))
        }
    }
}

@Composable
private fun SectionGap(stage: StageColors) {
    Spacer(Modifier.height(20.dp))
    HorizontalDivider(color = stage.divider)
    Spacer(Modifier.height(18.dp))
}

@Composable
private fun StepRow(n: Int, text: String, last: Boolean, accent: Color, onAccent: Color, line: Color) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (last) {
                Box(Modifier.size(26.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
                    Text("$n", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = onAccent)
                }
            } else {
                Surface(shape = CircleShape, color = Color.Transparent, border = BorderStroke(1.5.dp, accent), modifier = Modifier.size(26.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("$n", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = accent)
                    }
                }
                Box(Modifier.padding(vertical = 4.dp).width(1.5.dp).weight(1f).background(line))
            }
        }
        Spacer(Modifier.width(14.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (last) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.padding(top = 2.dp, bottom = if (last) 0.dp else 22.dp),
        )
    }
}

@Composable
private fun InfoRow(key: String, value: String, stage: StageColors) {
    Row(Modifier.fillMaxWidth()) {
        Text(key, style = MaterialTheme.typography.bodyMedium, color = stage.muted, modifier = Modifier.width(84.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun PageDots(current: Int, count: Int, stage: StageColors) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.Center,
    ) {
        repeat(count) { i ->
            val w by animateDpAsState(if (i == current) 18.dp else 6.dp, label = "dot")
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .height(6.dp)
                    .width(w)
                    .clip(CircleShape)
                    .background(if (i == current) stage.onGround else stage.accent),
            )
        }
    }
}

/** 하단 고정: 결과 확인 (모든 장에서 보임) */
@Composable
private fun VerificationBar(
    saved: String?,
    saving: Boolean,
    uncertain: Boolean,
    askManual: Boolean,
    stage: StageColors,
    onConfirm: () -> Unit,
    onReject: () -> Unit,
    onManual: () -> Unit = {},
    onAnother: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 8.dp)) {
        // '맞아요' → 질문 영역이 저장 완료 표시로 바뀜 (원이 그려진 뒤 체크가 튀어나옴)
        AnimatedContent(
            targetState = saved,
            contentKey = { it != null },
            transitionSpec = {
                (fadeIn(tween(220, delayMillis = 80)) + scaleIn(tween(260, delayMillis = 80, easing = EaseOutQuart), initialScale = 0.94f))
                    .togetherWith(fadeOut(tween(100)))
                    .using(SizeTransform(clip = false))
            },
            label = "verify",
        ) { savedText ->
        if (savedText != null) {
            SavedConfirmation(savedText, stage)
        } else {
        Column {
            Text(
                if (uncertain) "판독이 확실하지 않아요" else "결과가 정확한가요?",
                style = MaterialTheme.typography.titleSmall,
                color = stage.onGround,
            )
            Spacer(Modifier.height(10.dp))
            val primaryColors = ButtonDefaults.buttonColors(
                containerColor = stage.onGround, contentColor = stage.ground,
                // 저장 중에도 버튼 모양은 그대로 (흐려지지 않게) 두고 진행 표시만 보여 줌
                disabledContainerColor = stage.onGround, disabledContentColor = stage.ground,
            )
            val secondaryColors = ButtonDefaults.outlinedButtonColors(contentColor = stage.onGround, disabledContentColor = stage.onGround)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (uncertain) {
                    // 불확실하면 '다시 확인'이 주 동작
                    Button(onClick = onReject, colors = primaryColors, shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                        Icon(if (askManual) Icons.Filled.Edit else Icons.Filled.AutoAwesome, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (askManual) "직접 입력" else "AI로 다시 확인", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(onClick = onConfirm, enabled = !saving, colors = secondaryColors, border = BorderStroke(1.dp, stage.outline),
                        shape = MaterialTheme.shapes.medium, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                        ConfirmLabel(saving, stage.onGround)
                    }
                } else {
                    Button(onClick = onConfirm, enabled = !saving, colors = primaryColors, shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                        ConfirmLabel(saving, stage.ground)
                    }
                    OutlinedButton(onClick = onReject, colors = secondaryColors, border = BorderStroke(1.dp, stage.outline),
                        shape = MaterialTheme.shapes.medium, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                        Text("아니에요", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    uncertain && askManual -> "재질을 직접 고르면 그 기준으로 다시 찾아요."
                    uncertain -> "AI가 사진을 한 번 더 확인해요. 결과가 맞다면 '맞아요'를 눌러 주세요."
                    askManual -> "'아니에요'를 누르면 재질을 직접 고를 수 있어요. '맞아요'는 학습 데이터로 저장돼요."
                    else -> "'아니에요'를 누르면 AI가 사진을 한 번 더 확인해요. '맞아요'는 학습 데이터로 저장돼요."
                },
                style = MaterialTheme.typography.bodySmall,
                color = stage.hint,
            )
            if (uncertain && !askManual) {
                // AI 확인이 안 될 때(한도 초과 등)도 사용자가 직접 바로잡을 수 있게
                TextButton(
                    onClick = onManual,
                    colors = ButtonDefaults.textButtonColors(contentColor = stage.onGround),
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Filled.Edit, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("재질 직접 고르기", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        }
        }
        TextButton(
            onClick = onAnother,
            colors = ButtonDefaults.textButtonColors(contentColor = stage.hint),
            modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp),
        ) {
            Icon(Icons.Filled.CameraAlt, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("다른 물건 찍기", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun ConfirmLabel(saving: Boolean, color: Color) {
    if (saving) {
        CircularProgressIndicator(Modifier.size(18.dp), color = color, strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        Text("저장 중", style = MaterialTheme.typography.labelLarge)
    } else {
        Text("맞아요", style = MaterialTheme.typography.labelLarge)
    }
}

/** 저장 완료 표시: 원이 그려진 뒤 체크 표시가 살짝 튀어나옴. 시스템 '애니메이션 끄기' 설정이면 바로 완성된 모습 */
@Composable
private fun SavedConfirmation(text: String, stage: StageColors) {
    val reduceMotion = rememberReduceMotion()
    val haptic = LocalHapticFeedback.current
    val ring = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val check = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (!reduceMotion) {
            ring.animateTo(1f, tween(420, easing = EaseOutQuart))
            check.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).drawBehind {
                drawArc(
                    color = stage.hint,
                    startAngle = -90f,
                    sweepAngle = 360f * ring.value,
                    useCenter = false,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                )
            },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Check, null,
                tint = stage.onGround,
                modifier = Modifier.size(24.dp).graphicsLayer {
                    scaleX = check.value; scaleY = check.value; alpha = check.value.coerceIn(0f, 1f)
                },
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("감사해요!", style = MaterialTheme.typography.titleMedium, color = stage.onGround)
            Spacer(Modifier.height(2.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = stage.hint)
        }
    }
}

/** 시스템 설정에서 애니메이션을 끈 사용자는 움직임 없이 바로 결과를 보여 줌 */
@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        try {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        } catch (e: Exception) {
            false
        }
    }
}

/** 이 화면이 떠 있는 동안 상태바·내비게이션바 아이콘 밝기를 바꾸고, 떠날 때 원래대로 */
@Composable
private fun LightSystemBarIcons(light: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    DisposableEffect(light) {
        val window = (view.context as? Activity)?.window
        val ctl = window?.let { WindowCompat.getInsetsController(it, view) }
        val prevStatus = ctl?.isAppearanceLightStatusBars
        val prevNav = ctl?.isAppearanceLightNavigationBars
        ctl?.isAppearanceLightStatusBars = light
        ctl?.isAppearanceLightNavigationBars = light
        onDispose {
            if (ctl != null && prevStatus != null && prevNav != null) {
                ctl.isAppearanceLightStatusBars = prevStatus
                ctl.isAppearanceLightNavigationBars = prevNav
            }
        }
    }
}

/** '아니에요 (직접 입력)': 재질·오염·깨짐·품목명을 사용자가 직접 입력 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManualInputSheet(
    labels: List<String>,
    initialLabel: String,
    onDismiss: () -> Unit,
    onSubmit: (label: String, contaminated: Boolean?, broken: Boolean, item: String) -> Unit,
) {
    var label by rememberSaveable { mutableStateOf(if (initialLabel in labels) initialLabel else labels.firstOrNull() ?: "") }
    var contam by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var broken by rememberSaveable { mutableStateOf(false) }
    var item by rememberSaveable { mutableStateOf("") }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
        ) {
            Text("정답을 알려 주세요", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(6.dp))
            Text(
                "고른 재질로 공식 배출 정보와 지역 규정을 다시 찾아요.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            FieldLabel("재질")
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                labels.forEach { option -> MaterialOption(option, selected = label == option) { label = option } }
            }

            FieldLabel("품목명 (선택)")
            OutlinedTextField(
                value = item, onValueChange = { item = it },
                placeholder = { Text("사탕 포장지, 유색 페트병") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
            )

            FieldLabel("오염 상태")
            val contamOptions = listOf<Pair<String, Boolean?>>("깨끗함" to false, "오염됨" to true, "모름" to null)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                contamOptions.forEachIndexed { i, (t, v) ->
                    SegmentedButton(
                        selected = contam == v,
                        onClick = { contam = v },
                        shape = SegmentedButtonDefaults.itemShape(i, contamOptions.size),
                    ) { Text(t) }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .toggleable(value = broken, role = Role.Switch, onValueChange = { broken = it })
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("깨져 있음", style = MaterialTheme.typography.bodyLarge)
                    Text("유리·도자기 등이 깨진 경우", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = broken, onCheckedChange = null)
            }

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = { onSubmit(label, contam, broken, item.trim()) },
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text("이 정보로 찾기", style = MaterialTheme.typography.titleSmall) }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("취소") }
        }
    }
}

/** 버튼처럼 보이지 않도록 점 + 글자만 (누를 수 없는 안내) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MaterialLegend(names: List<String>) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        names.forEach { name ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(materialTone(name).strong))
                Spacer(Modifier.width(6.dp))
                Text(name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun MaterialOption(option: String, selected: Boolean, onSelect: () -> Unit) {
    val tone = materialTone(option)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(if (selected) tone.container else Color.Transparent)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = tone.strong))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.size(10.dp).clip(CircleShape).background(tone.strong))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(option, style = MaterialTheme.typography.bodyLarge, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            MATERIAL_HINTS[option]?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ───────────────────────── 오류 ─────────────────────────
@Composable
fun ErrorScreen(message: String, canRetry: Boolean, onRetry: () -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .widthIn(max = MAX_CONTENT_WIDTH.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(72.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.CloudOff, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            Spacer(Modifier.height(20.dp))
            Text("분석을 마치지 못했어요", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(8.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))
            if (canRetry) {
                Button(onClick = onRetry, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth(0.7f).heightIn(min = 52.dp)) {
                    Text("같은 사진으로 다시 시도", style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.height(4.dp))
            }
            TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("처음으로") }
        }
    }
}

// ───────────────────────── 공용 ─────────────────────────
@Composable
private fun PhotoPreview(
    bitmap: Bitmap,
    height: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.extraLarge,
) {
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = "선택한 사진",
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .then(modifier),
    )
}

@Composable
private fun FieldLabel(title: String) {
    Spacer(Modifier.height(24.dp))
    Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(8.dp))
}


// ───────────────────────── 직접 검색 ─────────────────────────
private val SEARCH_EXAMPLES = listOf("우유팩", "컵라면 용기", "보조배터리", "깨진 유리", "무선 마우스", "프라이팬")

/** 홈의 검색창 모양 버튼 (실제 입력은 검색 화면에서) */
@Composable
private fun SearchEntry(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).semantics { contentDescription = "품목 이름으로 검색" },
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.secondary)
            Spacer(Modifier.width(10.dp))
            Text(
                "이름으로 찾기 (예: 우유팩, 보조배터리)",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** 검색 화면: 입력창(자동 포커스) + 최근 검색어 (없으면 예시) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    state: UiState.Search,
    recent: List<String>,
    onSearch: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var text by rememberSaveable(state.query) { mutableStateOf(state.query) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { if (!state.loading) runCatching { focus.requestFocus() } }
    val submit = { q: String ->
        if (q.isNotBlank()) {
            keyboard?.hide()
            onSearch(q)
        }
    }

    CenteredColumn(Modifier.imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(40) },
                placeholder = { Text("품목이나 재질 이름") },
                singleLine = true,
                enabled = !state.loading,
                shape = MaterialTheme.shapes.small,
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    when {
                        state.loading -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        text.isNotEmpty() -> IconButton(onClick = { text = "" }) { Icon(Icons.Filled.Close, "입력 지우기") }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit(text) }),
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
        }
        if (state.loading) {
            Text(
                "'${state.query}'의 버리는 방법을 찾고 있어요",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }

        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (recent.isNotEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("최근 검색", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f).semantics { heading() })
                        TextButton(onClick = onClear, enabled = !state.loading, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("전체 삭제", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                items(recent, key = { it }) { q ->
                    Row(
                        Modifier
                            .animateItem()
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clickable(enabled = !state.loading) { text = q; submit(q) }
                            .padding(start = 24.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.History, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(14.dp))
                        Text(q, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1)
                        IconButton(onClick = { onRemove(q) }, enabled = !state.loading) {
                            Icon(Icons.Filled.Close, "'$q' 검색 기록 삭제", Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            } else {
                item {
                    Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
                        Text("이렇게 찾아보세요", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(10.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SEARCH_EXAMPLES.forEach { ex ->
                                SuggestionChip(onClick = { text = ex; submit(ex) }, label = { Text(ex) }, enabled = !state.loading)
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "재질을 이미 알고 버리는 방법만 궁금할 때 쓰세요. 무엇인지 모르겠다면 사진으로 찍는 편이 정확해요.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** 검색 결과: 사진·판독 정보 없이 '버리는 방법' 한 장 */
@Composable
fun SearchResultScreen(
    state: UiState.SearchResult,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onImage: (Uri) -> Unit = {},
) {
    BackHandler(onBack = onBack)
    val capture = rememberCameraCapture(onImage)
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(onImage) }
    var showSourcePicker by rememberSaveable { mutableStateOf(false) }
    LightSystemBarIcons(light = false)
    val g = state.guide
    val stage = stageColors()
    val material = g.finalLabel ?: g.material
    val found = g.status != "uncertain" && g.status != "error" && material != null
    val unsure = found && g.lowConfidence == true  // 안내는 보여 주되 사진 확인을 권함
    val accent = MaterialTheme.colorScheme.secondary
    val onAccent = MaterialTheme.colorScheme.onSecondary

    Box(Modifier.fillMaxSize().background(stage.ground), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.fillMaxHeight().widthIn(max = MAX_CONTENT_WIDTH.dp).fillMaxWidth()) {
            // 사진 결과 화면과 같은 '처음으로' (검색으로 돌아가기는 아래 '다른 품목 검색' 버튼 · 뒤로가기)
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onHome, colors = ButtonDefaults.textButtonColors(contentColor = stage.hint),
                    modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("처음으로", style = MaterialTheme.typography.labelLarge)
                }
            }

            // 카드는 내용 높이만큼 (길면 카드 안에서 스크롤), 버튼은 항상 아래에
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp)) {
            Surface(
                color = stage.card,
                contentColor = stage.onCard,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(22.dp)) {
                    // ── 무엇을 찾았나
                    Column(Modifier.semantics(mergeDescendants = true) {}) {
                        if (found) {
                            val tone = materialTone(material!!)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(tone.strong))
                                Spacer(Modifier.width(7.dp))
                                Text(material, style = MaterialTheme.typography.labelLarge, color = tone.strong)
                                if (g.broken == true) {
                                    Text("  ·  깨짐", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                                }
                                if (unsure) {
                                    Text("  ·  ", style = MaterialTheme.typography.labelLarge, color = stage.muted)
                                    Icon(Icons.Filled.Warning, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.error)
                                    Spacer(Modifier.width(3.dp))
                                    Text("확실하지 않아요", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Warning, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                                Spacer(Modifier.width(6.dp))
                                Text("찾지 못했어요", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                        Text(state.query, style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            when {
                                !found -> g.message ?: "다른 이름으로 검색하거나 사진으로 찍어 주세요."
                                unsure -> g.message ?: "여러 재질일 수 있어 확실하지 않아요. 사진으로 확인하면 더 정확해요."
                                g.usedLlm == true -> "AI가 분리배출 가이드라인에서 해당 항목을 찾았어요"
                                g.official != null -> "이름으로 찾았어요 · 공식 정보 포함"
                                else -> "이름으로 찾았어요 · 분리배출 규정 기준"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = stage.muted,
                        )
                    }

                    if (found) {
                        SectionGap(stage)
                        // ── 버리는 방법 (순서)
                        Text("버리는 방법", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                        val pre = g.preSteps.orEmpty()
                        if (pre.isEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text("따로 준비할 것은 없어요.", style = MaterialTheme.typography.bodyMedium, color = stage.muted)
                        }
                        Spacer(Modifier.height(18.dp))
                        val steps = pre + (g.official?.method ?: g.method ?: "${material} 수거함에 넣습니다")
                        steps.forEachIndexed { i, t ->
                            StepRow(n = i + 1, text = t, last = i == steps.lastIndex, accent = accent, onAccent = onAccent, line = stage.divider)
                        }
                        g.official?.let { o ->
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Verified, null, Modifier.size(14.dp), tint = accent)
                                Spacer(Modifier.width(4.dp))
                                Text("공식 정보" + (o.source?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelSmall, color = stage.muted)
                            }
                        }
                        // ── 지역 규정 기준 (공식 정보와 문구가 다를 때만)
                        val local = g.method
                        val official = g.official?.method
                        if (official != null && local != null && local != official) {
                            Spacer(Modifier.height(16.dp))
                            Surface(color = stage.divider.copy(alpha = 0.6f), shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp)) {
                                    Text("지역 규정 기준", style = MaterialTheme.typography.labelMedium, color = stage.muted)
                                    Spacer(Modifier.height(2.dp))
                                    Text(local, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        SectionGap(stage)
                        // ── 근거 규정
                        Text("근거 규정", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                        Spacer(Modifier.height(6.dp))
                        g.sources.orEmpty().ifEmpty { listOf("지역 분리배출 규정") }.forEach {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = stage.muted, modifier = Modifier.padding(bottom = 3.dp))
                        }
                    }
                }
            }

            }
            Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // 확실하지 않거나 찾지 못했으면 사진 확인을 먼저 권함
                if (unsure || !found) {
                    Button(
                        onClick = { showSourcePicker = true },
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(containerColor = stage.card, contentColor = stage.onCard),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    ) {
                        Icon(Icons.Filled.CameraAlt, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("사진으로 확인하기", style = MaterialTheme.typography.titleMedium)
                    }
                }
                OutlinedButton(
                    onClick = onBack,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, stage.outline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = stage.onGround),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) {
                    Icon(Icons.Filled.Search, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("다른 품목 검색", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }

    if (showSourcePicker) {
        PhotoSourceSheet(
            onDismiss = { showSourcePicker = false },
            onCamera = { showSourcePicker = false; capture() },
            onGallery = {
                showSourcePicker = false
                pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
        )
    }
}


/** 설정의 테마 한 줄: 미리보기(바탕 위에 무대 색 카드·주 색·포인트 색) + 그 테마의 제목 글꼴로 쓴 이름 */
@Composable
private fun StyleOption(style: AppStyle, selected: Boolean, dark: Boolean, onClick: () -> Unit) {
    val pv = stylePreview(style, dark)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            // 미니 미리보기: 바탕(앞 화면) + 무대(결과 화면) + 주 색 버튼 + 포인트 점
            Box(Modifier.size(width = 64.dp, height = 48.dp).clip(RoundedCornerShape(8.dp)).background(pv.ground)) {
                Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(22.dp).background(pv.stage))
                Box(Modifier.align(Alignment.BottomStart).padding(6.dp).size(width = 24.dp, height = 8.dp)
                    .clip(RoundedCornerShape(3.dp)).background(pv.primary))
                Box(Modifier.align(Alignment.TopStart).padding(6.dp).size(8.dp).clip(CircleShape).background(pv.accent))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(style.label, style = pv.heading.copy(color = MaterialTheme.colorScheme.onSurface))
                Text(style.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            RadioButton(selected = selected, onClick = null)
        }
    }
}
