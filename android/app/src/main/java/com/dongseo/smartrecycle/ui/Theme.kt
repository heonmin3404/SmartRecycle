package com.dongseo.smartrecycle.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.dongseo.smartrecycle.R
import com.dongseo.smartrecycle.data.AppStyle

// ── 테마 4종 (설정에서 선택, 화면 모드 라이트/다크와 별개): 오션 · 크림 · 차콜 · 라벤더
// ── 딥 오션 팔레트: 남청(#0B2540) → 바다(#1F5F8B) → 안개(#7FA8C9) → 연안개(#DCE8F2) → 바탕(#F5F8FB)
//    한 색 계열의 명도 단계만 사용. 모든 글자 조합은 WCAG AA 대비(4.5:1) 이상을 계산해 확인함.
private val Navy = Color(0xFF0B2540)
private val Ocean = Color(0xFF1F5F8B)
private val Mist = Color(0xFF7FA8C9)
private val PaleMist = Color(0xFFDCE8F2)
private val Ground = Color(0xFFF5F8FB)
private val Ink = Color(0xFF10202F)

private val LightColors = lightColorScheme(
    primary = Navy,
    onPrimary = Color.White,
    primaryContainer = PaleMist,
    onPrimaryContainer = Navy,
    secondary = Ocean,
    onSecondary = Color.White,
    secondaryContainer = PaleMist,
    onSecondaryContainer = Navy,
    tertiary = Mist,
    onTertiary = Navy,
    background = Ground,
    onBackground = Ink,
    surface = Ground,
    onSurface = Ink,
    surfaceVariant = Color(0xFFE3EBF2),
    onSurfaceVariant = Color(0xFF4E6A82),
    outline = Color(0xFF5E7F9E),        // 버튼·입력란 테두리: 바탕 대비 3.9:1 (UI 부품 기준 3:1 이상)
    outlineVariant = Color(0xFFD5E0EA),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFEEF3F8),
    surfaceContainer = Color(0xFFE8EFF5),
    surfaceContainerHigh = Color(0xFFE1E9F1),
    surfaceContainerHighest = Color(0xFFD9E3EC),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA9CBEA),
    onPrimary = Navy,
    primaryContainer = Color(0xFF1F3F5E),
    onPrimaryContainer = PaleMist,
    secondary = Color(0xFF8DB9DE),
    onSecondary = Navy,
    secondaryContainer = Color(0xFF1F3F5E),
    onSecondaryContainer = PaleMist,
    tertiary = Mist,
    onTertiary = Navy,
    background = Color(0xFF0A1726),
    onBackground = Color(0xFFE3ECF4),
    surface = Color(0xFF0A1726),
    onSurface = Color(0xFFE3ECF4),
    surfaceVariant = Color(0xFF1C334B),
    onSurfaceVariant = Color(0xFFA3B6C7),
    outline = Color(0xFF6F869A),
    outlineVariant = Color(0xFF2A4058),
    surfaceContainerLowest = Color(0xFF13263A),
    surfaceContainerLow = Color(0xFF0F1F31),
    surfaceContainer = Color(0xFF13263A),
    surfaceContainerHigh = Color(0xFF172C42),
    surfaceContainerHighest = Color(0xFF223A53),
)

// ── Pretendard (SIL OFL 1.1, android/licenses/Pretendard-OFL.txt)
val Pretendard = FontFamily(
    Font(R.font.pretendard_regular, FontWeight.Normal),
    Font(R.font.pretendard_medium, FontWeight.Medium),
    Font(R.font.pretendard_semibold, FontWeight.SemiBold),
    Font(R.font.pretendard_bold, FontWeight.Bold),
)

// 한국어는 어절(문구) 단위로 줄바꿈 (Android 13 이상에서 적용, 그 이하는 기본 동작)
private val KoreanLineBreak = LineBreak.Paragraph.copy(wordBreak = LineBreak.WordBreak.Phrase)

private fun style(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0, family: FontFamily = Pretendard) = TextStyle(
    lineBreak = KoreanLineBreak,
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.em,
)

/**
 * 테마별 글꼴 조합. heading: 큰 제목(display·headline·titleLarge), body: 본문·버튼·라벨.
 * 한글 고딕 제목은 자간을 살짝 좁혀(-0.02~-0.03em) 단단하게, 세리프 제목은 자간을 거의 그대로 둠. 본문은 행간 약 1.5배.
 */
private fun typography(
    heading: FontFamily,
    body: FontFamily,
    headWeight: FontWeight = FontWeight.Bold,
    headTracking: Double = 1.0,   // 제목 자간 배율 (세리프·둥근 글꼴은 0에 가깝게)
): Typography {
    fun h(size: Int, line: Int, t: Double) = style(size, line, headWeight, t * headTracking, heading)
    return Typography(
        displaySmall = h(34, 42, -0.03),
        headlineLarge = h(30, 38, -0.03),
        headlineMedium = h(26, 34, -0.03),
        headlineSmall = h(22, 30, -0.025),
        titleLarge = h(20, 28, -0.02),
        titleMedium = style(16, 24, FontWeight.SemiBold, -0.01, body),
        titleSmall = style(14, 20, FontWeight.SemiBold, family = body),
        bodyLarge = style(16, 25, FontWeight.Normal, family = body),
        bodyMedium = style(14, 22, FontWeight.Normal, family = body),
        bodySmall = style(12, 18, FontWeight.Normal, family = body),
        labelLarge = style(14, 20, FontWeight.SemiBold, family = body),
        labelMedium = style(12, 16, FontWeight.Medium, 0.01, body),
        labelSmall = style(11, 16, FontWeight.Medium, 0.02, body),
    )
}

private fun shapes(small: Int, medium: Int, large: Int, extraLarge: Int) = Shapes(
    extraSmall = RoundedCornerShape((small * 0.6).toInt().dp),
    small = RoundedCornerShape(small.dp),        // 홈의 주 버튼
    medium = RoundedCornerShape(medium.dp),
    large = RoundedCornerShape(large.dp),
    extraLarge = RoundedCornerShape(extraLarge.dp), // 결과 카드
)

/**
 * 결과 화면의 '무대'(카드 뒤 짙은 바탕) 색.
 * ground: 바탕, card: 카드 면, onCard: 카드 글자, muted: 카드 보조 글자,
 * onGround: 바탕 위 글자, hint: 바탕 위 보조 글자, accent: 바탕 위 테두리·비활성 점
 */
@Immutable
data class StageColors(
    val ground: Color,
    val card: Color,
    val onCard: Color,
    val muted: Color,
    val onGround: Color,
    val hint: Color,
    val accent: Color,
    val outline: Color, // 바탕 위 버튼 테두리 (3:1 이상)
    val divider: Color,
)

/** 테마 하나 = 라이트·다크 색 + 결과 화면 무대 색 + 글꼴 + 모서리 */
@Immutable
private class Palette(
    val light: ColorScheme,
    val dark: ColorScheme,
    val stageLight: StageColors,
    val stageDark: StageColors,
    val typography: Typography,
    val shapes: Shapes,
)

// ── 오션 (기본): 위 딥 오션 팔레트 + Pretendard
private val OceanPalette = Palette(
    light = LightColors,
    dark = DarkColors,
    stageLight = StageColors(
        ground = Navy, card = Color.White, onCard = Navy,
        muted = Color(0xFF5E7489), onGround = Color.White, hint = Color(0xFFA9C3DA),
        accent = Ocean, outline = Mist, divider = Color(0xFFE3EBF2),
    ),
    stageDark = StageColors(
        ground = Color(0xFF07182A), card = Color(0xFF13263A), onCard = Color(0xFFE3ECF4),
        muted = Color(0xFFA3B6C7), onGround = Color(0xFFE3ECF4), hint = Color(0xFFA9C3DA),
        accent = Color(0xFF2F5A80), outline = Color(0xFF5A7FA5), divider = Color(0xFF223A53),
    ),
    typography = typography(Pretendard, Pretendard),
    shapes = shapes(10, 14, 18, 24),
)

// ── 크림: 옅은 크림 바탕 + 짙은 숲 초록, 제목은 세리프(고운바탕), 본문은 Pretendard. 모서리는 작게
//    (편집 디자인·잡지 느낌. 대비: 본문 13.3:1, 포인트 초록 6.0:1, 테두리 3.3:1)
val GowunBatang = FontFamily(
    Font(R.font.gowunbatang_regular, FontWeight.Normal),
    Font(R.font.gowunbatang_bold, FontWeight.Bold),
)
private val Forest = Color(0xFF1F3D2C)
private val Cream = Color(0xFFF7F1E6)
private val CreamPalette = Palette(
    light = lightColorScheme(
        primary = Forest, onPrimary = Color(0xFFFFFDF8),
        primaryContainer = Color(0xFFE3E8D6), onPrimaryContainer = Forest,
        secondary = Color(0xFF44633A), onSecondary = Color(0xFFFFFDF8),
        secondaryContainer = Color(0xFFE3E8D6), onSecondaryContainer = Forest,
        tertiary = Color(0xFF8A7A4E), onTertiary = Color.White,
        background = Cream, onBackground = Color(0xFF1E2A22),
        surface = Cream, onSurface = Color(0xFF1E2A22),
        surfaceVariant = Color(0xFFEDE5D5), onSurfaceVariant = Color(0xFF5C5F52),
        outline = Color(0xFF8A8670), outlineVariant = Color(0xFFE2D9C6),
        surfaceContainerLowest = Color(0xFFFFFDF8), surfaceContainerLow = Color(0xFFF3ECDF),
        surfaceContainer = Color(0xFFEFE7D8), surfaceContainerHigh = Color(0xFFEAE1D0),
        surfaceContainerHighest = Color(0xFFE4DAC7),
    ),
    dark = darkColorScheme(
        primary = Color(0xFFC9D8B8), onPrimary = Color(0xFF0E1A12),
        primaryContainer = Color(0xFF2C4232), onPrimaryContainer = Color(0xFFE3E8D6),
        secondary = Color(0xFFB2C99C), onSecondary = Color(0xFF0E1A12),
        secondaryContainer = Color(0xFF2C4232), onSecondaryContainer = Color(0xFFE3E8D6),
        tertiary = Color(0xFFD6C79A), onTertiary = Color(0xFF16140F),
        background = Color(0xFF16140F), onBackground = Color(0xFFEDE6D8),
        surface = Color(0xFF16140F), onSurface = Color(0xFFEDE6D8),
        surfaceVariant = Color(0xFF2B271F), onSurfaceVariant = Color(0xFFB3AC9C),
        outline = Color(0xFF827D6C), outlineVariant = Color(0xFF332E25),
        surfaceContainerLowest = Color(0xFF211E17), surfaceContainerLow = Color(0xFF1B1813),
        surfaceContainer = Color(0xFF211E17), surfaceContainerHigh = Color(0xFF29251D),
        surfaceContainerHighest = Color(0xFF332E25),
    ),
    stageLight = StageColors(
        ground = Forest, card = Color(0xFFFFFDF8), onCard = Color(0xFF1E2A22),
        muted = Color(0xFF5F6355), onGround = Cream, hint = Color(0xFFC9D2B6),
        accent = Color(0xFF44633A), outline = Color(0xFF8FA383), divider = Color(0xFFECE5D6),
    ),
    stageDark = StageColors(
        ground = Color(0xFF0E1A12), card = Color(0xFF1C2A20), onCard = Color(0xFFEDE6D8),
        muted = Color(0xFFA9B39F), onGround = Color(0xFFEDE6D8), hint = Color(0xFFB9C4AA),
        accent = Color(0xFF3E5A40), outline = Color(0xFF6F8A6A), divider = Color(0xFF2C3A2F),
    ),
    typography = typography(GowunBatang, Pretendard, headTracking = 0.0),
    shapes = shapes(6, 10, 14, 18),
)

// ── 차콜: 먹색 + 주황 포인트 하나, IBM Plex Sans KR. 모서리를 거의 없애 단정하게
//    (대비: 본문 16.2:1, 포인트 주황 5.2:1, 테두리 3.8:1)
val IbmPlexSansKr = FontFamily(
    Font(R.font.ibmplexsanskr_regular, FontWeight.Normal),
    Font(R.font.ibmplexsanskr_medium, FontWeight.Medium),
    Font(R.font.ibmplexsanskr_semibold, FontWeight.SemiBold),
    Font(R.font.ibmplexsanskr_bold, FontWeight.Bold),
)
private val Charcoal = Color(0xFF17171A)
private val CharcoalPalette = Palette(
    light = lightColorScheme(
        primary = Charcoal, onPrimary = Color.White,
        primaryContainer = Color(0xFFE6E6E4), onPrimaryContainer = Charcoal,
        secondary = Color(0xFFB83C0B), onSecondary = Color.White,
        secondaryContainer = Color(0xFFF7E1D6), onSecondaryContainer = Color(0xFF5A1E06),
        tertiary = Color(0xFF6B6B70), onTertiary = Color.White,
        background = Color(0xFFF4F4F2), onBackground = Charcoal,
        surface = Color(0xFFF4F4F2), onSurface = Charcoal,
        surfaceVariant = Color(0xFFE6E6E4), onSurfaceVariant = Color(0xFF5C5C61),
        outline = Color(0xFF7C7C82), outlineVariant = Color(0xFFDADAD8),
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFEFEFED),
        surfaceContainer = Color(0xFFEAEAE8), surfaceContainerHigh = Color(0xFFE4E4E2),
        surfaceContainerHighest = Color(0xFFDDDDDB),
    ),
    dark = darkColorScheme(
        primary = Color(0xFFECECEE), onPrimary = Color(0xFF111113),
        primaryContainer = Color(0xFF2A2A2E), onPrimaryContainer = Color(0xFFECECEE),
        secondary = Color(0xFFFB9A5B), onSecondary = Color(0xFF111113),
        secondaryContainer = Color(0xFF4A2512), onSecondaryContainer = Color(0xFFFFDCC8),
        tertiary = Color(0xFFA8A8AE), onTertiary = Color(0xFF111113),
        background = Color(0xFF111113), onBackground = Color(0xFFECECEE),
        surface = Color(0xFF111113), onSurface = Color(0xFFECECEE),
        surfaceVariant = Color(0xFF26262A), onSurfaceVariant = Color(0xFFA8A8AE),
        outline = Color(0xFF6E6E74), outlineVariant = Color(0xFF2E2E33),
        surfaceContainerLowest = Color(0xFF1C1C1F), surfaceContainerLow = Color(0xFF17171A),
        surfaceContainer = Color(0xFF1C1C1F), surfaceContainerHigh = Color(0xFF232327),
        surfaceContainerHighest = Color(0xFF2E2E33),
    ),
    stageLight = StageColors(
        ground = Charcoal, card = Color.White, onCard = Charcoal,
        muted = Color(0xFF606065), onGround = Color(0xFFF4F4F2), hint = Color(0xFFBDBDC2),
        accent = Color(0xFFB83C0B), outline = Color(0xFF7C7C82), divider = Color(0xFFE7E7E5),
    ),
    stageDark = StageColors(
        ground = Color(0xFF0A0A0C), card = Color(0xFF1C1C1F), onCard = Color(0xFFECECEE),
        muted = Color(0xFFA8A8AE), onGround = Color(0xFFECECEE), hint = Color(0xFFB5B5BA),
        accent = Color(0xFF7A3A14), outline = Color(0xFF6E6E74), divider = Color(0xFF2E2E33),
    ),
    typography = typography(IbmPlexSansKr, IbmPlexSansKr, headTracking = 0.5),
    shapes = shapes(4, 6, 8, 12),
)

// ── 라벤더: 차가운 연보라 바탕 + 짙은 자두색 무대 + 보라 포인트, 둥근 고운돋움. 모서리를 크게 해 부드럽게
//    (크림·차콜과 겹치지 않는 차가운 색 계열. 대비: 본문 15.2:1, 포인트 6.1:1, 테두리 3.2:1)
//    고운돋움은 굵기가 하나라 제목도 보통 굵기로
val GowunDodum = FontFamily(Font(R.font.gowundodum_regular, FontWeight.Normal))
private val Plum = Color(0xFF2A1B4D)
private val LavenderPalette = Palette(
    light = lightColorScheme(
        primary = Color(0xFF3A2468), onPrimary = Color.White,
        primaryContainer = Color(0xFFE7E0F8), onPrimaryContainer = Color(0xFF2A1B4D),
        secondary = Color(0xFF6B3FC4), onSecondary = Color.White,
        secondaryContainer = Color(0xFFE7E0F8), onSecondaryContainer = Color(0xFF2A1B4D),
        tertiary = Color(0xFF8A6FBF), onTertiary = Color.White,
        background = Color(0xFFF5F3FB), onBackground = Color(0xFF1F1A33),
        surface = Color(0xFFF5F3FB), onSurface = Color(0xFF1F1A33),
        surfaceVariant = Color(0xFFE9E5F5), onSurfaceVariant = Color(0xFF5E5878),
        outline = Color(0xFF8A84A6), outlineVariant = Color(0xFFDDD7EE),
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF0EDF9),
        surfaceContainer = Color(0xFFEBE7F6), surfaceContainerHigh = Color(0xFFE5E0F3),
        surfaceContainerHighest = Color(0xFFDFD9EF),
    ),
    dark = darkColorScheme(
        primary = Color(0xFFCFC3F0), onPrimary = Color(0xFF0D0A18),
        primaryContainer = Color(0xFF3A2C63), onPrimaryContainer = Color(0xFFE7E0F8),
        secondary = Color(0xFFB9A3F5), onSecondary = Color(0xFF0D0A18),
        secondaryContainer = Color(0xFF3A2C63), onSecondaryContainer = Color(0xFFE7E0F8),
        tertiary = Color(0xFFC6B8EE), onTertiary = Color(0xFF14111F),
        background = Color(0xFF14111F), onBackground = Color(0xFFECE8F7),
        surface = Color(0xFF14111F), onSurface = Color(0xFFECE8F7),
        surfaceVariant = Color(0xFF2A2540), onSurfaceVariant = Color(0xFFADA6C6),
        outline = Color(0xFF7A7396), outlineVariant = Color(0xFF332D4C),
        surfaceContainerLowest = Color(0xFF1E1A2E), surfaceContainerLow = Color(0xFF191626),
        surfaceContainer = Color(0xFF1E1A2E), surfaceContainerHigh = Color(0xFF262138),
        surfaceContainerHighest = Color(0xFF332D4C),
    ),
    stageLight = StageColors(
        ground = Plum, card = Color.White, onCard = Color(0xFF1F1A33),
        muted = Color(0xFF625C7C), onGround = Color(0xFFF5F3FB), hint = Color(0xFFCFC3F0),
        accent = Color(0xFF6B3FC4), outline = Color(0xFF9A8CC8), divider = Color(0xFFECE8F6),
    ),
    stageDark = StageColors(
        ground = Color(0xFF0D0A18), card = Color(0xFF1E1A2E), onCard = Color(0xFFECE8F7),
        muted = Color(0xFFADA6C6), onGround = Color(0xFFECE8F7), hint = Color(0xFFC6B8EE),
        accent = Color(0xFF4A3A80), outline = Color(0xFF7E70B0), divider = Color(0xFF332D4C),
    ),
    typography = typography(GowunDodum, Pretendard, headWeight = FontWeight.Normal, headTracking = 0.0),
    shapes = shapes(14, 18, 22, 28),
)

private fun palette(style: AppStyle): Palette = when (style) {
    AppStyle.OCEAN -> OceanPalette
    AppStyle.CREAM -> CreamPalette
    AppStyle.CHARCOAL -> CharcoalPalette
    AppStyle.LAVENDER -> LavenderPalette
}

private val LocalStage = staticCompositionLocalOf { OceanPalette.stageLight }

@Composable
fun SmartRecycleTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    style: AppStyle = AppStyle.OCEAN,
    content: @Composable () -> Unit,
) {
    val p = palette(style)
    CompositionLocalProvider(LocalStage provides if (darkTheme) p.stageDark else p.stageLight) {
        MaterialTheme(
            colorScheme = if (darkTheme) p.dark else p.light,
            typography = p.typography,
            shapes = p.shapes,
            content = content,
        )
    }
}

@Composable
fun stageColors(): StageColors = LocalStage.current

/** 창 바탕색 (화면 전환 중 깜빡임 방지용, MainActivity) */
fun windowBackground(style: AppStyle, dark: Boolean): Int =
    (if (dark) palette(style).dark else palette(style).light).background.let { c ->
        android.graphics.Color.argb(255, (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())
    }

/** 설정의 테마 고르기 미리보기: 바탕 · 주 색 · 포인트 색 · 결과 화면 무대 색 · 제목 글꼴 */
@Immutable
data class StylePreview(val ground: Color, val primary: Color, val accent: Color, val stage: Color, val heading: TextStyle)

fun stylePreview(style: AppStyle, dark: Boolean): StylePreview {
    val p = palette(style)
    val c = if (dark) p.dark else p.light
    return StylePreview(c.background, c.primary, c.secondary, (if (dark) p.stageDark else p.stageLight).ground, p.typography.titleLarge)
}

/**
 * 재질별 식별 색상 (분리수거함 라벨처럼 한눈에 구분되도록).
 * strong    : 점·재질명 글자 (흰 카드 위 5.2:1 이상)
 * onStrong  : strong 위 글자
 * container : 선택된 재질 줄 같은 넓은 면
 * ink       : container 위 본문 글자 (8:1 이상)
 * inkSoft   : container 위 보조 글자 (5.8:1 이상)
 */
@Immutable
data class MaterialTone(
    val strong: Color,
    val onStrong: Color,
    val container: Color,
    val ink: Color,
    val inkSoft: Color,
)

private val LIGHT_TONES = mapOf(
    "종이" to Color(0xFF7A5A2E),
    "투명PET" to Color(0xFF1565A8),
    "플라스틱" to Color(0xFFB0500A),
    "비닐" to Color(0xFF6A45B0),
    "캔·고철" to Color(0xFF455A64),
    "유리병" to Color(0xFF00796B),
    "일반" to Color(0xFF5F6368),
    "스티로폼" to Color(0xFF55702A),
    "전자제품" to Color(0xFF8E3A63),
    "전지" to Color(0xFFB3261E),
)

private val DARK_TONES = mapOf(
    "종이" to Color(0xFFE0C08F),
    "투명PET" to Color(0xFF9CCBF0),
    "플라스틱" to Color(0xFFF5B27A),
    "비닐" to Color(0xFFC9B3F2),
    "캔·고철" to Color(0xFFB0C4CE),
    "유리병" to Color(0xFF7FD6C9),
    "일반" to Color(0xFFC4C7C5),
    "스티로폼" to Color(0xFFBFD992),
    "전자제품" to Color(0xFFEFA9CB),
    "전지" to Color(0xFFF2B8B5),
)

@Composable
fun materialTone(label: String): MaterialTone {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val key = if (label == "캔") "캔·고철" else label
    return if (dark) {
        val s = DARK_TONES[key] ?: DARK_TONES.getValue("일반")
        MaterialTone(
            strong = s,
            onStrong = Color(0xFF151816),
            container = lerp(scheme.surfaceContainerLowest, s, 0.20f),
            ink = lerp(s, Color.White, 0.6f),
            inkSoft = s,
        )
    } else {
        val s = LIGHT_TONES[key] ?: LIGHT_TONES.getValue("일반")
        MaterialTone(
            strong = s,
            onStrong = Color.White,
            container = lerp(scheme.surfaceContainerLowest, s, 0.14f),
            ink = lerp(s, scheme.onSurface, 0.55f),
            inkSoft = lerp(s, scheme.onSurface, 0.30f),
        )
    }
}
