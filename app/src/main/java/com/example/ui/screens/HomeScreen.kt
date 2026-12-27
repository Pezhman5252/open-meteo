package com.example.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.LinearEasing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.data.local.MountainEntity
import com.example.data.remote.WeatherResponse
import com.example.data.remote.HourlyData
import com.example.data.remote.CurrentWeather
import com.example.data.remote.WeatherUnits
import com.example.ui.util.MountaineeringHelper
import com.example.ui.util.SafetyStatus
import com.example.ui.util.PersianDateHelper
import com.example.ui.util.WeatherCodeHelper
import com.example.ui.util.WeatherMetricIcons
import com.example.ui.risk.RiskAggregation
import com.example.ui.risk.RiskAssessment
import com.example.ui.risk.RiskLevel
import com.example.ui.risk.RiskMetric
import com.example.ui.risk.RiskPalette
import com.example.ui.risk.RiskPolicy
import com.example.ui.risk.RiskReason
import com.example.ui.weather.WeatherUiState
import com.example.ui.weather.WeatherViewModel
import com.example.ui.theme.*
import com.example.ui.theme.isDark

@Composable
fun getTextColor(alpha: Float = 1f): Color {
    val isDark = MaterialTheme.colorScheme.background.isDark
    val base = if (isDark) Color.White else Color(0xFF0F172A)
    return if (alpha == 1f) base else base.copy(alpha = alpha)
}

@Composable
fun getAccentColor(): Color {
    val isDark = MaterialTheme.colorScheme.background.isDark
    return if (isDark) Color(0xFF00FFE0) else Color(0xFF005F55)
}

@Composable
fun getPrecipitationAccentColor(active: Boolean, isSnow: Boolean = false): Color {
    val isDark = MaterialTheme.colorScheme.background.isDark
    if (!active) return getTextColor(0.45f)
    // Rain and snow use the same phenomenon accents as the condition icon core
    // so the precipitation summary never disagrees with the sky-condition card.
    return WeatherCodeHelper.getConditionAccentColor(
        code = if (isSnow) 71 else 61,
        isDay = 1,
        isDark = isDark
    )
}

internal data class PrecipitationOutlook(
    val probabilityAvailable: Boolean,
    val probability: Int,
    val weatherCode: Int,
    val temperatureC: Double?,
    val isSnow: Boolean,
    val snowAmountCm: Double?,
    val phaseKnown: Boolean = false
)

private fun validOutlookTemperature(value: Double?): Double? =
    value?.takeIf { it.isFinite() && it >= -90.0 && it <= 60.0 }

/**
 * Resolves the highest precipitation probability across the current hour and the
 * following [hours] window, together with the weather code/temperature of that
 * representative hour so rain vs snow is shown consistently across all cards.
 *
 * Missing/corrupt probability entries stay unknown instead of becoming 0%/100%;
 * the outlook reports `probabilityAvailable = false` when no valid entry exists.
 * Invalid snow/temperature/code values are preserved as unknown (null/-1).
 */
internal fun resolvePrecipitationOutlook(
    hourly: HourlyData?,
    index: Int,
    fallbackWeatherCode: Int,
    fallbackTemperatureC: Double?,
    fallbackSnowfallCm: Double? = null,
    temperatureOffsetC: Double = 0.0,
    hours: Int = 3,
    currentHourWeatherCode: Int? = null,
    currentHourTemperatureC: Double? = null,
    snowfallUnit: String? = "cm"
): PrecipitationOutlook {
    fun fallbackOutlook(): PrecipitationOutlook {
        val temperatureC = validOutlookTemperature(fallbackTemperatureC)
        val fallbackCode = WeatherCodeHelper.normalizeWeatherCode(fallbackWeatherCode)
            .takeIf { it in 0..99 }
            ?.let { WeatherCodeHelper.normalizePrecipitationCode(it, temperatureC) }
            ?: WeatherCodeHelper.UNKNOWN_CODE
        val snowAmountCm = MountaineeringHelper.normalizeSnowfallCmOrNull(fallbackSnowfallCm, snowfallUnit)
        val phaseKnown = WeatherCodeHelper.isPrecipitationCode(fallbackCode) ||
            (snowAmountCm != null && snowAmountCm > 0.05)
        return PrecipitationOutlook(
            probabilityAvailable = false,
            probability = 0,
            weatherCode = fallbackCode,
            temperatureC = temperatureC,
            isSnow = (snowAmountCm != null && snowAmountCm > 0.05) ||
                (fallbackCode in 0..99 &&
                    WeatherCodeHelper.isSnowOrIcePrecipitation(fallbackCode, temperatureC)),
            snowAmountCm = snowAmountCm,
            phaseKnown = phaseKnown
        )
    }

    val probabilities = hourly?.precipitationProbability
    if (hourly == null || probabilities == null || index !in probabilities.indices) {
        return fallbackOutlook()
    }

    val endExclusive = (index + hours.coerceAtLeast(1)).coerceAtMost(probabilities.size)
    var bestIdx: Int? = null
    var bestProb = -1
    for (i in index until endExclusive) {
        val candidate = MountaineeringHelper.sanitizeProbabilityPercentOrNull(probabilities.getOrNull(i))
            ?: continue
        if (bestIdx == null || candidate > bestProb) {
            bestIdx = i
            bestProb = candidate
        }
    }

    val probabilityAvailable = bestIdx != null
    val targetIdx = bestIdx ?: index
    val targetTemperatureRaw = if (targetIdx == index && currentHourTemperatureC != null) {
        currentHourTemperatureC
    } else {
        hourly.temperature2m.getOrNull(targetIdx)?.plus(temperatureOffsetC)
    }
    val temperatureC = if (targetTemperatureRaw != null) {
        // A present-but-corrupt target-hour temperature stays unknown rather
        // than borrowing the fallback/current-hour temperature.
        validOutlookTemperature(targetTemperatureRaw)
    } else {
        validOutlookTemperature(fallbackTemperatureC)
    }
    val rawCode = if (targetIdx == index && currentHourWeatherCode != null) {
        currentHourWeatherCode
    } else {
        hourly.weatherCode.getOrNull(targetIdx) ?: fallbackWeatherCode
    }
    val normalizedRawCode = WeatherCodeHelper.normalizeWeatherCode(rawCode)
    val normalizedCode = if (normalizedRawCode in 0..99) {
        WeatherCodeHelper.normalizePrecipitationCode(normalizedRawCode, temperatureC)
    } else {
        WeatherCodeHelper.UNKNOWN_CODE
    }
    val hourlySnowRaw = hourly.snowfall?.getOrNull(targetIdx)
    val snowAmountCm = when {
        hourlySnowRaw != null -> MountaineeringHelper.normalizeSnowfallCmOrNull(hourlySnowRaw, snowfallUnit)
        targetIdx == index ->
            MountaineeringHelper.normalizeSnowfallCmOrNull(fallbackSnowfallCm, snowfallUnit)
        else -> null
    }
    val phaseKnown = WeatherCodeHelper.isPrecipitationCode(normalizedCode) ||
        (snowAmountCm != null && snowAmountCm > 0.05)
    return PrecipitationOutlook(
        probabilityAvailable = probabilityAvailable,
        probability = if (probabilityAvailable) bestProb.coerceIn(0, 100) else 0,
        weatherCode = normalizedCode,
        temperatureC = temperatureC,
        isSnow = (snowAmountCm != null && snowAmountCm > 0.05) ||
            (normalizedCode in 0..99 &&
                WeatherCodeHelper.isSnowOrIcePrecipitation(normalizedCode, temperatureC)),
        snowAmountCm = snowAmountCm,
        phaseKnown = phaseKnown
    )
}

@Composable
fun getCardBgColor(darkOverride: Color = Color(0xFF0C101B)): Color {
    val isDark = MaterialTheme.colorScheme.background.isDark
    return if (isDark) darkOverride else Color.White
}

@Composable
fun getCardBorderStroke(tagColor: Color? = null): BorderStroke {
    val isDark = MaterialTheme.colorScheme.background.isDark
    val color = when {
        tagColor != null -> {
            val alphaVal = if (isDark) 0.35f else 0.65f
            tagColor.copy(alpha = alphaVal)
        }
        isDark -> Color.White.copy(alpha = 0.08f)
        else -> Color(0xFFE2E8F0)
    }
    return BorderStroke(1.dp, color)
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: WeatherViewModel,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.weatherUiState.collectAsStateWithLifecycle()
    val pinnedList by viewModel.pinnedMountains.collectAsStateWithLifecycle()
    val selectedMountain by viewModel.selectedMountain.collectAsStateWithLifecycle()
    val selectedAltitude by viewModel.selectedAltitude.collectAsStateWithLifecycle()
    val lastUpdatedTime by viewModel.lastUpdatedTime.collectAsStateWithLifecycle()

    val offlineErrorEvent by viewModel.offlineErrorEvent.collectAsStateWithLifecycle()
    val cachedMountainIds by viewModel.cachedMountainIds.collectAsStateWithLifecycle()
    val allMountains by viewModel.allMountains.collectAsStateWithLifecycle()

    val cachedMountains = remember(allMountains, cachedMountainIds) {
        allMountains.filter { it.id in cachedMountainIds }
    }

    if (offlineErrorEvent != null) {
        AlertDialog(
            onDismissRequest = { viewModel.clearOfflineErrorEvent() },
            title = {
                Text(
                    text = "عدم دسترسی به پیش‌بینی آفلاین",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontFamily = Vazirmatn
                )
            },
            text = {
                Text(
                    text = "اطلاعات هواشناسی قله «${offlineErrorEvent?.persianName}» قبلاً به صورت آنلاین بارگذاری نشده است و در حافظه گوشی شما موجود نیست. لطفا برای بارگیری اولیه به اینترنت متصل شوید یا قله دیگری را انتخاب کنید.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 22.sp,
                    fontFamily = Vazirmatn
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.clearOfflineErrorEvent() }) {
                    Text("متوجه شدم", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, fontFamily = Vazirmatn)
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(20.dp)
        )
    }

    var showBottomSheet by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("home_screen_root")
    ) {
        when (val state = uiState) {
                is WeatherUiState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(
                                modifier = Modifier.testTag("loading_indicator"),
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 3.dp
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "درحال تحلیل جبهه‌های هوای قله...",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                is WeatherUiState.Success -> {
                    HomeScreenContent(
                        viewModel = viewModel,
                        mountain = state.mountain,
                        weather = state.weather,
                        pinnedCount = pinnedList.size,
                        selectedAltitude = selectedAltitude,
                        lastUpdatedTime = lastUpdatedTime,
                        onChangePeakClick = { showBottomSheet = true },
                        onSearchClick = onSearchClick,
                        isOffline = state.isOffline,
                        offlineTime = state.offlineTime
                    )
                }
                is WeatherUiState.Error -> {
                    val (errorIcon, errorColor, errorBg) = when (state.errorType) {
                        com.example.ui.weather.WeatherErrorType.NO_INTERNET -> Triple(
                            androidx.compose.material.icons.Icons.Default.WifiOff,
                            Color(0xFFE05A00),
                            Color(0xFFE05A00).copy(alpha = 0.12f)
                        )
                        com.example.ui.weather.WeatherErrorType.TIMEOUT -> Triple(
                            androidx.compose.material.icons.Icons.Default.HourglassEmpty,
                            Color(0xFFD97706),
                            Color(0xFFD97706).copy(alpha = 0.12f)
                        )
                        com.example.ui.weather.WeatherErrorType.SERVER_ERROR -> Triple(
                            androidx.compose.material.icons.Icons.Default.CloudOff,
                            Color(0xFFDC2626),
                            Color(0xFFDC2626).copy(alpha = 0.12f)
                        )
                        com.example.ui.weather.WeatherErrorType.UNKNOWN -> Triple(
                            androidx.compose.material.icons.Icons.Default.Warning,
                            MaterialTheme.colorScheme.error,
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.2f)
                        )
                    }

                    val scrollState = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Top,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Spacer(modifier = Modifier.height(40.dp))
                        Box(
                            modifier = Modifier
                                .size(88.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(errorBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = errorIcon,
                                contentDescription = "Error Icon",
                                tint = errorColor,
                                modifier = Modifier.size(44.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(24.dp))
                        Text(
                            text = state.message,
                            fontSize = 14.sp,
                            color = errorColor,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            lineHeight = 24.sp,
                            modifier = Modifier.fillMaxWidth(),
                            fontFamily = Vazirmatn
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(
                            onClick = { selectedMountain?.let { viewModel.fetchWeather(it) } },
                            modifier = Modifier
                                .testTag("retry_button")
                                .height(48.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = errorColor,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(imageVector = Icons.Default.Refresh, contentDescription = "Retry")
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("سیگنال‌گیری مجدد", fontWeight = FontWeight.Bold, fontSize = 13.sp, fontFamily = Vazirmatn)
                        }

                        if (cachedMountains.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(36.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                            Spacer(modifier = Modifier.height(24.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "قله‌های دارای پیش‌بینی آفلاین (ذخیره شده):",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontFamily = Vazirmatn,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { viewModel.clearAllCachedWeather() },
                                    colors = ButtonDefaults.textButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    ),
                                    contentPadding = PaddingValues(horizontal = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "پاکسازی کش",
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "حذف کل کش",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = Vazirmatn
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                cachedMountains.forEach { mount ->
                                    val cachedTime = viewModel.getCachedTimeForMountain(mount.id) ?: "نامشخص"
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { viewModel.selectMountain(mount) },
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                        ),
                                        shape = RoundedCornerShape(12.dp),
                                        border = getCardBorderStroke()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Terrain,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(24.dp)
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = mount.persianName,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        fontFamily = Vazirmatn
                                                    )
                                                    Text(
                                                        text = "${mount.persianProvince} • بروزرسانی: $cachedTime",
                                                        fontSize = 10.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                                        fontFamily = Vazirmatn,
                                                        lineHeight = 16.sp
                                                    )
                                                }
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = "${PersianDateHelper.formatToPersianDigits(mount.altitude)} م",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontFamily = Vazirmatn
                                                )
                                                IconButton(
                                                    onClick = { viewModel.clearCachedWeatherForMountain(mount.id) },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Delete,
                                                        contentDescription = "حذف کش قله",
                                                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom sheet for quickly choosing pinned mountains
            if (showBottomSheet) {
                val isDark = MaterialTheme.colorScheme.background.isDark
                val sheetBg = if (isDark) Color(0xFF080C14) else MaterialTheme.colorScheme.surface
                val textColor = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface
                val textMuted = if (isDark) Color.White.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                val textUltraMuted = if (isDark) Color.White.copy(alpha = 0.35f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                val accentColor = if (isDark) Color(0xFF00FFE0) else Color(0xFF00897B)
                val cardBgNormal = if (isDark) Color(0xFF0E121B) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                val cardBgSelected = if (isDark) Color(0xFF00FFE0).copy(alpha = 0.04f) else Color(0xFF00897B).copy(alpha = 0.12f)
                val borderNormal = if (isDark) Color.White.copy(alpha = 0.05f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)

                ModalBottomSheet(
                    onDismissRequest = { showBottomSheet = false },
                    sheetState = sheetState,
                    containerColor = sheetBg,
                    scrimColor = Color.Black.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    dragHandle = {
                        Box(
                            modifier = Modifier
                                .padding(vertical = 12.dp)
                                .size(width = 44.dp, height = 4.dp)
                                .clip(RoundedCornerShape(100))
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            accentColor.copy(alpha = 0.4f),
                                            if (isDark) Color(0xFF4A00E0).copy(alpha = 0.4f) else accentColor.copy(alpha = 0.2f)
                                        )
                                    )
                                )
                        )
                    },
                    modifier = Modifier.testTag("pinned_selection_sheet")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(start = 22.dp, end = 22.dp, bottom = 24.dp)
                    ) {
                        // Header block with Tech Badge
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = "جابجایی سریع بین قله‌ها",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 17.sp,
                                    color = textColor
                                )
                                Text(
                                    text = "انتقال رادار هواشناسی میان ارتفاعات نشانه‌گذاری‌شده",
                                    fontSize = 10.sp,
                                    color = textMuted,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                            
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(accentColor.copy(alpha = 0.08f))
                                    .border(1.dp, accentColor.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                                    .clickable {
                                        showBottomSheet = false
                                        onSearchClick()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = "Search Peak",
                                        tint = accentColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "جستجوی قله جدید",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = accentColor
                                    )
                                }
                            }
                        }

                        if (pinnedList.isEmpty()) {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, borderNormal),
                                colors = CardDefaults.cardColors(
                                    containerColor = cardBgNormal
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color(0xFFFFB300).copy(alpha = 0.05f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.FavoriteBorder,
                                            contentDescription = "Empty",
                                            tint = Color(0xFFFFB300),
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(
                                        text = "هیچ قله‌ای اضافه نشده است",
                                        fontWeight = FontWeight.Black,
                                        fontSize = 13.sp,
                                        color = textColor
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "از بخش بانک قله‌ها می‌توانید صعودهای محبوب و پرطرفدار را نشانه‌گذاری و ذخیره کنید.",
                                        fontSize = 10.sp,
                                        color = textMuted,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        lineHeight = 16.sp
                                    )
                                    Spacer(modifier = Modifier.height(18.dp))
                                    androidx.compose.material3.Button(
                                        onClick = {
                                            showBottomSheet = false
                                            onSearchClick()
                                        },
                                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                            containerColor = accentColor.copy(alpha = 0.12f),
                                            contentColor = accentColor
                                        ),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
                                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Search,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "جستجوی قله جدید",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Black
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(pinnedList, key = { it.id }) { mount ->
                                    val isSelected = mount.id == selectedMountain?.id
                                    
                                    val borderStroke = if (isSelected) {
                                        BorderStroke(
                                            width = 1.2.dp,
                                            brush = Brush.horizontalGradient(
                                                colors = listOf(
                                                    accentColor,
                                                    if (isDark) Color(0xFF4A00E0) else accentColor
                                                )
                                            )
                                        )
                                    } else {
                                        BorderStroke(0.6.dp, borderNormal)
                                    }

                                    val cardBackground = if (isSelected) {
                                        cardBgSelected
                                    } else {
                                        cardBgNormal
                                    }

                                    Card(
                                        onClick = {
                                            viewModel.selectMountain(mount)
                                            showBottomSheet = false
                                        },
                                        modifier = Modifier.fillMaxWidth().testTag("mount_switch_item_${mount.id}"),
                                        shape = RoundedCornerShape(18.dp),
                                        border = borderStroke,
                                        colors = CardDefaults.cardColors(
                                            containerColor = cardBackground
                                        )
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                // Left: Peak details
                                                Row(
                                                    modifier = Modifier.weight(1f),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    val peakIcon = when {
                                                        mount.isCustom -> Icons.Default.Person
                                                        mount.type == "ski_resort" -> Icons.Default.AcUnit
                                                        mount.type == "international_peak" -> Icons.Default.Language
                                                        else -> Icons.Default.FilterHdr
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .size(34.dp)
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(
                                                                if (isSelected) accentColor.copy(alpha = 0.12f)
                                                                else if (isDark) Color.White.copy(alpha = 0.03f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                                                            ),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(
                                                            imageVector = peakIcon,
                                                            contentDescription = "Peak Target",
                                                            tint = if (isSelected) accentColor else textColor.copy(alpha = 0.5f),
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                    Column {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                        ) {
                                                            Text(
                                                                text = mount.persianName,
                                                                fontWeight = FontWeight.Black,
                                                                fontSize = 14.sp,
                                                                color = textColor
                                                            )
                                                            if (isSelected) {
                                                                val activeTone = RiskPalette.tone(RiskLevel.SAFE, isDark)
                                                                Surface(
                                                                    shape = RoundedCornerShape(100),
                                                                    color = activeTone.container,
                                                                    border = BorderStroke(0.6.dp, activeTone.border)
                                                                ) {
                                                                    Text(
                                                                        text = "رادار فعال",
                                                                        fontSize = 8.sp,
                                                                        fontWeight = FontWeight.Black,
                                                                        color = activeTone.tint,
                                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        Text(
                                                            text = "${mount.persianProvince} • رشته کوه ${mount.range ?: "نامشخص"}",
                                                            fontSize = 9.sp,
                                                            color = textMuted,
                                                            fontWeight = FontWeight.Bold,
                                                            maxLines = 1,
                                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }

                                                // Right: Altitude + Quick Toggle love button to unpin
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = "${PersianDateHelper.formatToPersianDigits(mount.altitude)} متر",
                                                        fontWeight = FontWeight.Black,
                                                        fontSize = 13.sp,
                                                        color = if (isSelected) accentColor else textColor
                                                    )
                                                    
                                                    Spacer(modifier = Modifier.width(2.dp))
                                                    
                                                    IconButton(
                                                        onClick = {
                                                            viewModel.togglePin(mount)
                                                        },
                                                        modifier = Modifier.size(36.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Favorite,
                                                            contentDescription = "Unpin",
                                                            tint = Color(0xFFFF2A5F),
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            }

                                            // Sub-info: GPS indicator in tech layout
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(0.6.dp)
                                                    .background(borderNormal)
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = run {
                                                        val latDir = if (mount.latitude >= 0) "N" else "S"
                                                        val lonDir = if (mount.longitude >= 0) "E" else "W"
                                                        "مختصات: $latDir ${PersianDateHelper.formatToPersianDigits(kotlin.math.abs(mount.latitude))}° / $lonDir ${PersianDateHelper.formatToPersianDigits(kotlin.math.abs(mount.longitude))}°"
                                                    },
                                                    fontSize = 8.sp,
                                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                                    color = textUltraMuted,
                                                    fontWeight = FontWeight.Medium
                                                )
                                                Text(
                                                    text = "شناسه موقعیت: ${PersianDateHelper.formatToPersianDigits(mount.id)}",
                                                    fontSize = 8.sp,
                                                    color = textUltraMuted,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

@Composable
fun OfflineBanner(offlineTime: String?) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFFFFF7ED), // Very soft warm/orange warning background
            contentColor = Color(0xFFC2410C)   // Warm orange/brown text color
        ),
        border = BorderStroke(1.dp, Color(0xFFFFEDD5))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFFEA580C).copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = androidx.compose.material.icons.Icons.Default.WifiOff,
                    contentDescription = null,
                    tint = Color(0xFFEA580C),
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "ارتباط قطع است (مشاهده آفلاین قله)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "اطلاعات زیر ذخیره شده از ساعت $offlineTime است. برای دیدن هواشناسی بروز، اتصال اینترنت خود را برقرار کنید.",
                    fontSize = 10.sp,
                    lineHeight = 16.sp,
                    color = Color(0xFF9A3412)
                )
            }
        }
    }
}

/**
 * A single shared wall-clock "minute tick" for the home screen.
 *
 * Returns the current epoch-minute. The value changes only when a minute
 * boundary is crossed (at most once per real minute), so any
 * `remember(..., minuteTick, ...)` block that includes it in its keys
 * re-executes at most once per minute — not once per recomposition, and not
 * via N independent timers.
 *
 * This replaces six separate `while (coroutineContext.isActive) {
 * delay(delayToNextMinute); tick++ }` loops (one per home-screen section)
 * with a single lifecycle-aware timer:
 *   • One wake-up per minute instead of six.
 *   • Stops while the app is not STARTED (background / screen off), so it
 *     consumes zero CPU/battery when the user has the app open but idle.
 *
 * Create ONCE (in [HomeScreenContent]) and pass the returned [Long] down to
 * the section composables; do NOT call this inside each section (that would
 * re-create independent timers).
 */
@Composable
fun rememberMinuteTick(): Long {
    val tick = remember { androidx.compose.runtime.mutableStateOf(System.currentTimeMillis() / 60000L) }
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        // Runs only while the app is at least STARTED (visible / screen on);
        // cancelled + restarted automatically around lifecycle changes, so the
        // per-minute wake-up costs zero battery in the background or screen-off.
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                val now = System.currentTimeMillis()
                kotlinx.coroutines.delay(60000L - (now % 60000L))
                tick.value = System.currentTimeMillis() / 60000L
            }
        }
    }
    return tick.value
}

@Composable
fun HomeScreenContent(
    viewModel: WeatherViewModel,
    mountain: MountainEntity,
    weather: WeatherResponse,
    pinnedCount: Int,
    selectedAltitude: Int?,
    lastUpdatedTime: String,
    onChangePeakClick: () -> Unit,
    onSearchClick: () -> Unit,
    isOffline: Boolean = false,
    offlineTime: String? = null
) {
    val activeAltitude = selectedAltitude ?: mountain.altitude
    val selectedDaysCount by viewModel.dailyForecastDaysCount.collectAsStateWithLifecycle()
    val goldenWindowDaysCount by viewModel.goldenWindowDaysCount.collectAsStateWithLifecycle()
    val isPremium by viewModel.isPremium.collectAsStateWithLifecycle()
    val peakTemp = weather.current?.temperature2m ?: 0.0

    // ONE shared minute clock for every section on this screen (replaces six
    // independent per-section timers — see rememberMinuteTick). Lifecycle-aware:
    // it pauses while the app is in the background.
    val minuteTick = rememberMinuteTick()

    var isRefreshing by remember { mutableStateOf(false) }
    // Distinguishes WHICH trigger started the refresh: the drag gesture shows the pull
    // header; the manual button only spins its own icon — they never share a UI.
    var refreshSourceIsGesture by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    // Central transient status toast (replaces the bottom-anchored Snackbar for refresh feedback).
    var refreshToast by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    val refreshToastAlpha = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(refreshToast) {
        val toast = refreshToast ?: return@LaunchedEffect
        refreshToastAlpha.snapTo(0f)
        refreshToastAlpha.animateTo(
            1f,
            androidx.compose.animation.core.tween(220, easing = androidx.compose.animation.core.FastOutSlowInEasing)
        )
        kotlinx.coroutines.delay(3000)
        refreshToastAlpha.animateTo(
            0f,
            androidx.compose.animation.core.tween(280, easing = androidx.compose.animation.core.FastOutSlowInEasing)
        )
        if (refreshToast?.second == toast.second) refreshToast = null
    }

    val handleRefresh = { fromGesture: Boolean ->
        if (!isRefreshing) {
            isRefreshing = true
            refreshSourceIsGesture = fromGesture
            viewModel.refreshCurrentMountainWeather { isSuccess ->
                isRefreshing = false
                refreshSourceIsGesture = false
                refreshToast = if (isSuccess) {
                    true to "داده‌ها بروزرسانی شد"
                } else {
                    false to "خطا در دریافت داده - بررسی اتصال"
                }
            }
        }
    }

    val handleTogglePin = { mountainToPin: MountainEntity ->
        viewModel.togglePin(mountainToPin) { newPinnedState ->
            coroutineScope.launch {
                val msg = if (newPinnedState) {
                    "«${mountainToPin.persianName}» به علاقه‌مندی‌ها اضافه شد"
                } else {
                    "«${mountainToPin.persianName}» از علاقه‌مندی‌ها حذف شد"
                }
                snackbarHostState.showSnackbar(msg)
            }
        }
    }

    val lazyListState = rememberLazyListState()
    var pullDistance by remember { mutableFloatStateOf(0f) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val refreshThresholdPx = remember(density) { with(density) { 90.dp.toPx() } }

    // ─────────────────────────────────────────────────────────────────────
    // DELIBERATE PULL-TO-REFRESH — final semantics (user-specified):
    //  1. A fast fling/drag that ARRIVES at the top never shows the pull label
    //     and never refreshes — regardless of leftover overscroll.
    //  2. The pull arms ONLY at the START of a fresh drag that begins while the
    //     list is ALREADY resting at the very top (DragInteraction.Start gate).
    //  3. Once armed and the drag passes the threshold, the refresh commits
    //     INSTANTLY mid-drag — no "release" step.
    // ─────────────────────────────────────────────────────────────────────
    val view = androidx.compose.ui.platform.LocalView.current
    val isRefreshingState = rememberUpdatedState(isRefreshing)
    val pullArmed = remember { mutableStateOf(false) }
    // Timestamp of the last scroll event that occurred while the list was AWAY from
    // the very top. A drag that begins within 300ms of it is a "traveling arrival"
    // (fast scroll from below / a still-moving fling) and must NEVER arm — this
    // closes the race where DragInteraction.Start is processed after the fling
    // has already reached the top.
    val lastAwayScrollMs = remember { mutableStateOf(0L) }

    // Arm the pull ONLY for a fresh drag that starts while the list has been
    // resting at the very top for at least 300ms.
    LaunchedEffect(lazyListState) {
        lazyListState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is androidx.compose.foundation.interaction.DragInteraction.Start -> {
                    val top = lazyListState.firstVisibleItemIndex == 0 &&
                            lazyListState.firstVisibleItemScrollOffset == 0
                    val fresh = android.os.SystemClock.uptimeMillis() - lastAwayScrollMs.value > 300L
                    pullArmed.value = top && fresh && !isRefreshingState.value
                }
                is androidx.compose.foundation.interaction.DragInteraction.Stop,
                is androidx.compose.foundation.interaction.DragInteraction.Cancel -> {
                    pullArmed.value = false
                    // Safety net: if the drag ends with (near-)zero velocity and no fling
                    // is dispatched, the header must not hang open mid-pull.
                    if (pullDistance > 0f) pullDistance = 0f
                }
            }
        }
    }

    val pullScrollConnection = remember(isRefreshing, refreshThresholdPx) {
        object : NestedScrollConnection {
            private fun atVeryTop(): Boolean =
                lazyListState.firstVisibleItemIndex == 0 &&
                        lazyListState.firstVisibleItemScrollOffset == 0

            // Gentle progressive resistance — the real anti-fling protection is the
            // fresh-drag gate above, so the curve stays light enough that a normal
            // deliberate pull (≈ 400 px) reliably crosses the threshold.
            private fun dampedDelta(raw: Float): Float {
                val maxPull = refreshThresholdPx * 2.2f
                if (pullDistance >= maxPull) return 0f
                val t = pullDistance / maxPull
                return raw * 0.85f * (1f - 0.4f * t)
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Any scroll motion while away from the top marks the list as "moving".
                if (!atVeryTop()) {
                    lastAwayScrollMs.value = android.os.SystemClock.uptimeMillis()
                }
                // Drag in progress: consume upward motion to retract the pull indicator.
                if (available.y < 0f && pullDistance > 0f) {
                    pullDistance = maxOf(0f, pullDistance + available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0f && atVeryTop() && !isRefreshing) {
                    if (pullArmed.value) {
                        val before = pullDistance
                        pullDistance = (pullDistance + dampedDelta(available.y)).coerceAtLeast(0f)
                        // Refresh commits the INSTANT the live drag crosses the threshold.
                        if (before < refreshThresholdPx && pullDistance >= refreshThresholdPx) {
                            view.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
                            pullDistance = 0f
                            pullArmed.value = false
                            handleRefresh(true)
                        }
                    }
                    // ALWAYS consume the leftover at top: an unarmed arrival (fast scroll
                    // from below) shows NO label, and consuming prevents the Android-12
                    // stretch overscroll from activating and swallowing the drag stream
                    // (which would starve the armed path of its deltas).
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pullDistance > 0f) {
                    pullDistance = 0f
                }
                pullArmed.value = false
                return Velocity.Zero
            }
        }
    }

    // Compute altitude step meteorological metrics dynamically using the same
    // lapse-rate / relative-layer wind / wet-bulb phase contract as the safety core.
    val adjustedCurrent = remember(weather.current, weather.hourly, weather.utcOffsetSeconds, weather.hourlyUnits, mountain, activeAltitude) {
        val current = weather.current ?: return@remember null
        MountaineeringHelper.createAdjustedCurrentWeatherForAltitude(
            cur = current,
            hourly = weather.hourly,
            mountainAltitude = mountain.altitude,
            targetAltitude = activeAltitude,
            mountainName = mountain.name,
            lat = mountain.latitude,
            lon = mountain.longitude,
            apiUtcOffsetSeconds = weather.utcOffsetSeconds,
            units = weather.hourlyUnits
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(pullScrollConnection)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Pull-to-refresh indicator — exclusive to the drag gesture. Shown only while
            // the finger holds the pull (or while a GESTURE-initiated refresh runs).
            // The manual button NEVER opens it — it spins its own icon in the hero card.
            androidx.compose.animation.AnimatedVisibility(
                visible = pullDistance > 4f || (isRefreshing && refreshSourceIsGesture),
                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(),
                exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically()
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = getCardBgColor(Color(0xFF0C1220)),
                    border = BorderStroke(1.dp, getAccentColor().copy(alpha = 0.30f))
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 16.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(22.dp)) {
                            if (isRefreshing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.2.dp,
                                    color = getAccentColor()
                                )
                            } else {
                                // Determinate progress ring mirroring the drag distance
                                val sweepFraction = (pullDistance / refreshThresholdPx).coerceIn(0f, 1f)
                                val trackColor = getTextColor(0.10f)
                                val progressColor = getAccentColor()
                                androidx.compose.foundation.Canvas(modifier = Modifier.size(20.dp)) {
                                    drawCircle(
                                        color = trackColor,
                                        style = Stroke(width = 5f)
                                    )
                                    drawArc(
                                        color = progressColor,
                                        startAngle = -90f,
                                        sweepAngle = 360f * sweepFraction,
                                        useCenter = false,
                                        style = Stroke(width = 5f, cap = StrokeCap.Round)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (isRefreshing) "درحال دریافت آخرین اطلاعات هواشناسی..." else "برای بروزرسانی ادامه دهید",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = getTextColor(),
                            fontFamily = Vazirmatn,
                            maxLines = 1
                        )
                    }
                }
            }

            LazyColumn(
                state = lazyListState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("home_screen_content_scrollable"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (isOffline) {
                    item(key = "offline_banner", contentType = "banner") {
                        OfflineBanner(offlineTime = offlineTime)
                    }
                }

                // Top Selected Mountain Title Card (Interactive Cockpit)
                item(key = "hero_card", contentType = "hero") {
                    MountainHeroCard(
                        mountain = mountain,
                        selectedAltitude = selectedAltitude,
                        lastUpdatedTime = lastUpdatedTime,
                        weather = weather,
                        pinnedCount = pinnedCount,
                        isPremium = isPremium,
                        isOffline = isOffline,
                        isRefreshing = isRefreshing,
                        minuteTick = minuteTick,
                        onAltitudeSelected = { alt -> viewModel.setSelectedAltitude(alt) },
                        onChangeClick = onChangePeakClick,
                        onPinToggle = { handleTogglePin(mountain) },
                        onRefreshClick = { handleRefresh(false) },
                        onBillingTrigger = { viewModel.triggerBilling(true) }
                    )
                }

                // Climbing Safety Status Card (Reactively adjusts to selected altitude)
                item(key = "climbing_safety", contentType = "safety") {
                    weather.current?.let { rawCurrent ->
                        ClimbingSafetyCard(
                            viewModel = viewModel,
                            current = rawCurrent,
                            hourly = weather.hourly,
                            altitude = activeAltitude,
                            mountain = mountain,
                            minutely15 = weather.minutely15,
                            units = weather.hourlyUnits,
                            daily = weather.daily,
                            apiUtcOffsetSeconds = weather.utcOffsetSeconds,
                            minuteTick = minuteTick
                        )
                    }
                }

                // Current weather conditions card (detailed description, temperature)
                item(key = "current_weather", contentType = "weather") {
                    adjustedCurrent?.let { current ->
                        CurrentWeatherSection(
                            current = current,
                            hourly = weather.hourly,
                            daily = weather.daily,
                            altitude = activeAltitude,
                            mountain = mountain,
                            units = weather.hourlyUnits,
                            apiUtcOffsetSeconds = weather.utcOffsetSeconds
                        )
                    }
                }

                // Mountaineering specialized statistics
                item(key = "mountaineering_stats", contentType = "stats") {
                    adjustedCurrent?.let { current ->
                        MountaineeringStatsSection(
                            current = current,
                            altitude = activeAltitude,
                            daily = weather.daily,
                            hourly = weather.hourly,
                            mountain = mountain,
                            units = weather.hourlyUnits,
                            apiUtcOffsetSeconds = weather.utcOffsetSeconds,
                            minuteTick = minuteTick
                        )
                    }
                }

                // Horizontal Hourly Forecast (24 hrs)
                item(key = "hourly_forecast", contentType = "hourly") {
                    weather.hourly?.let { hourly ->
                        HourlyForecastSection(
                            viewModel = viewModel,
                            hourly = hourly,
                            altitude = activeAltitude,
                            mountain = mountain,
                            minutely15 = weather.minutely15,
                            daily = weather.daily,
                            units = weather.hourlyUnits,
                            apiUtcOffsetSeconds = weather.utcOffsetSeconds,
                            minuteTick = minuteTick
                        )
                    }
                }

                // Standing Golden Window Section (safe climbing windows for 3/7/16 days!)
                item(key = "golden_windows", contentType = "golden") {
                    GoldenWindowSection(
                        viewModel = viewModel,
                        hourly = weather.hourly,
                        daily = weather.daily,
                        altitude = activeAltitude,
                        mountain = mountain,
                        selectedDaysCount = goldenWindowDaysCount,
                        onDaysCountChanged = { days -> viewModel.setGoldenWindowDaysCount(days) },
                        units = weather.hourlyUnits,
                        apiUtcOffsetSeconds = weather.utcOffsetSeconds,
                        minuteTick = minuteTick
                    )
                }

                // Interactive Multi-Range Daily Forecast
                item(key = "daily_forecast", contentType = "daily") {
                    weather.daily?.let { daily ->
                        DailyForecastSection(
                            viewModel = viewModel,
                            daily = daily,
                            hourly = weather.hourly,
                            altitude = activeAltitude,
                            mountain = mountain,
                            selectedDaysCount = selectedDaysCount,
                            onDaysCountChanged = { days -> viewModel.setDailyForecastDaysCount(days) },
                            units = weather.hourlyUnits,
                            apiUtcOffsetSeconds = weather.utcOffsetSeconds,
                            minuteTick = minuteTick
                        )
                    }
                }
            }
        }

        // Transient status toast — floats ABOVE the bottom navigation bar (never under it),
        // centered horizontally, with a soft fade/slide so it reads clearly without
        // covering any actionable content. Used for refresh + pin feedback.
        androidx.compose.animation.AnimatedVisibility(
            visible = refreshToast != null,
            enter = androidx.compose.animation.fadeIn() +
                    androidx.compose.animation.slideInVertically(
                        initialOffsetY = { it / 3 },
                        animationSpec = androidx.compose.animation.core.tween(240, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                    ),
            exit = androidx.compose.animation.fadeOut() +
                    androidx.compose.animation.slideOutVertically(
                        targetOffsetY = { it / 3 },
                        animationSpec = androidx.compose.animation.core.tween(220, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                    ),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 145.dp, start = 32.dp, end = 32.dp)
        ) {
            val toast = refreshToast
            val toastSuccess = toast?.first ?: true
            val toastColor = if (toastSuccess) {
                if (MaterialTheme.colorScheme.background.isDark) Color(0xFF00E676) else Color(0xFF2E7D32)
            } else {
                if (MaterialTheme.colorScheme.background.isDark) Color(0xFFFF5252) else Color(0xFFC62828)
            }
            Surface(
                shape = RoundedCornerShape(100),
                color = getCardBgColor(Color(0xFF101626)),
                border = BorderStroke(1.dp, toastColor.copy(alpha = 0.45f)),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (toastSuccess) Icons.Default.CheckCircle else Icons.Default.CloudOff,
                        contentDescription = null,
                        tint = toastColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = toast?.second ?: "",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = getTextColor(),
                        fontFamily = Vazirmatn,
                        maxLines = 1
                    )
                }
            }
        }

        // Snackbar retained ONLY for pin/unpin feedback (short messages, bottom position acceptable)
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp, start = 16.dp, end = 16.dp)
        ) { snackbarData ->
            Snackbar(
                snackbarData = snackbarData,
                containerColor = if (MaterialTheme.colorScheme.background.isDark) Color(0xFF1E293B) else Color(0xFF0F172A),
                contentColor = Color.White,
                shape = RoundedCornerShape(16.dp)
            )
        }
    }
}

// ============================================================
// Golden Window (پنجره طلایی هوشمند)
// ============================================================

data class GoldenWindow(
    val startHour: Int,
    val endHour: Int,
    val startTime: String? = null,
    val endTime: String? = null,
    val durationHours: Int = 0,
    val durationMinutes: Int = 0,
    val startRawTime: String = "",   // برای تشخیص روز
    val endRawTime: String = ""      // برای تشخیص روز
) {
    val formattedDuration: String
        get() {
            val totalMins = if (durationMinutes > 0) durationMinutes else durationHours * 60
            return when {
                totalMins == 0 -> "۰ دقیقه"
                totalMins < 60 -> "${PersianDateHelper.formatToPersianDigits(totalMins)} دقیقه"
                totalMins % 60 == 0 -> "${PersianDateHelper.formatToPersianDigits(totalMins / 60)} ساعت"
                else -> "${PersianDateHelper.formatToPersianDigits(totalMins / 60)} ساعت و ${PersianDateHelper.formatToPersianDigits(totalMins % 60)} دقیقه"
            }
        }
}

/**
 * An hour can only be certified as an ideal golden-window slot when the
 * critical observations are present and finite. Missing/corrupt fields must
 * never be coerced into friendly defaults (0°C, calm wind, clear sky).
 */
internal fun hasRequiredGoldenWindowObservations(
    hourly: HourlyData?,
    index: Int,
    units: com.example.data.remote.WeatherUnits? = null
): Boolean {
    if (hourly == null || index !in hourly.time.indices) return false
    val tempUnit = units?.temperature2m
    val windUnit = units?.windSpeed10m ?: "km/h"
    val wind80Unit = units?.windSpeed80m ?: windUnit
    val gustUnit = units?.windGusts10m ?: windUnit
    val precipUnit = units?.precipitation ?: "mm"
    val snowUnit = units?.snowfall ?: "cm"

    val timestampOk = parseGoldenHourMinute(hourly.time.getOrNull(index)) != null
    val temperatureOk = MountaineeringHelper.normalizeTemperatureOrNull(
        hourly.temperature2m?.getOrNull(index),
        tempUnit
    ) != null
    val windOk = MountaineeringHelper.normalizeWindSpeedOrNull(
        hourly.windSpeed10m?.getOrNull(index),
        windUnit
    ) != null
    // Optional fallback layers may be absent, but a present corrupt value must
    // never silently fall back to a fabricated calm/dry reading.
    val wind80Raw = hourly.windSpeed80m?.getOrNull(index)
    val wind80Ok = wind80Raw == null ||
        MountaineeringHelper.normalizeWindSpeedOrNull(wind80Raw, wind80Unit) != null
    val gustRaw = hourly.windGusts10m?.getOrNull(index)
    val gustOk = gustRaw == null ||
        MountaineeringHelper.normalizeWindSpeedOrNull(gustRaw, gustUnit) != null
    val weatherOk = hourly.weatherCode?.getOrNull(index)?.let { it in 0..99 } == true
    val precipitationOk = MountaineeringHelper.normalizePrecipitationOrNull(
        hourly.precipitation?.getOrNull(index),
        precipUnit
    ) != null
    val snowfallOk = MountaineeringHelper.normalizeSnowfallCmOrNull(
        hourly.snowfall?.getOrNull(index),
        snowUnit
    ) != null
    val probabilityOk = hourly.precipitationProbability?.getOrNull(index)?.let { it in 0..100 } == true
    val humidityRaw = hourly.relativeHumidity2m?.getOrNull(index)
    val humidityOk = humidityRaw == null ||
        MountaineeringHelper.sanitizeHumidityOrNull(humidityRaw) != null
    val visibilityRaw = hourly.visibility?.getOrNull(index)
    val visibilityOk = visibilityRaw == null ||
        MountaineeringHelper.resolveVisibilityMeters(visibilityRaw) != null
    val isDayRaw = hourly.isDay?.getOrNull(index)
    val isDayOk = isDayRaw == null || isDayRaw == 0 || isDayRaw == 1
    // Visibility may legitimately be missing on some models; cloud cover is the
    // documented fallback proxy, so only cloud cover is mandatory here.
    val cloudOk = MountaineeringHelper.sanitizeCloudCover(hourly.cloudCover?.getOrNull(index)) != null
    val freezingLevelOk = MountaineeringHelper.validFreezingLevelMeters(
        hourly.freezingLevelHeight?.getOrNull(index)
    ) != null
    val capeOk = MountaineeringHelper.sanitizeCapeOrNull(hourly.cape?.getOrNull(index)) != null
    return timestampOk && temperatureOk && windOk && wind80Ok && gustOk &&
        weatherOk && precipitationOk && snowfallOk && probabilityOk &&
        humidityOk && visibilityOk && isDayOk && cloudOk && freezingLevelOk && capeOk
}

/** True when at least one hour in the range has complete observations for evaluation. */
internal fun hasUsableGoldenWindowData(
    hourly: HourlyData?,
    startIdx: Int,
    endIdx: Int,
    units: com.example.data.remote.WeatherUnits? = null
): Boolean {
    if (hourly == null) return false
    val start = startIdx.coerceIn(0, hourly.time.size)
    val end = endIdx.coerceIn(start, hourly.time.size)
    if (start >= end) return false
    return (start until end).any { hasRequiredGoldenWindowObservations(hourly, it, units) }
}

/**
 * Free accounts only expose 3-day golden windows; premium keeps 7/16-day
 * selections. Invalid/stale values fall back to the always-allowed 3 days.
 */
internal fun resolveEffectiveGoldenWindowDays(
    selectedDaysCount: Int,
    isPremium: Boolean
): Int {
    if (selectedDaysCount == 3) return 3
    if (isPremium && (selectedDaysCount == 7 || selectedDaysCount == 16)) {
        return selectedDaysCount
    }
    return 3
}

/**
 * Index-based day range used only when hourly timestamps cannot be matched to a
 * forecast date. When `currentHourIdx` is unknown (-1), day zero starts at 0
 * instead of shifting the range into the previous day.
 */
internal fun resolveFallbackGoldenDayRange(currentHourIdx: Int, dayIndex: Int): Pair<Int, Int> {
    val safeDayIndex = dayIndex.coerceAtLeast(0)
    val baseDayStart = if (currentHourIdx >= 0) (currentHourIdx / 24) * 24 else 0
    val dayStart = baseDayStart + 24 * safeDayIndex
    val start = if (safeDayIndex == 0 && currentHourIdx >= 0) {
        maxOf(dayStart, currentHourIdx)
    } else {
        dayStart
    }
    return Pair(start, dayStart + 24)
}

private fun parseGoldenHourMinute(rawTime: String?): String? {
    if (rawTime.isNullOrBlank()) return null
    val match = Regex("""^\d{4}-\d{2}-\d{2}T(\d{2}):(\d{2})""").find(rawTime) ?: return null
    val hour = match.groupValues[1].toIntOrNull() ?: return null
    val minute = match.groupValues[2].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return String.format(java.util.Locale.US, "%02d:%02d", hour, minute)
}

fun findGoldenWindows(
    hourly: HourlyData?,
    altitude: Int,
    mountain: MountainEntity,
    startIdxParam: Int = 0,
    endIdxParam: Int = 24,
    units: com.example.data.remote.WeatherUnits? = null
): List<GoldenWindow> {
    if (hourly == null || hourly.time.isEmpty()) return emptyList()

    val startIdx = startIdxParam.coerceIn(0, hourly.time.size)
    val endIdx = endIdxParam.coerceIn(startIdx, hourly.time.size)

    val sourceElev = mountain.altitude.toDouble()
    val targetElev = altitude.toDouble()
    val lapseOffset = (sourceElev - targetElev) * 0.0065
    val tempUnit = units?.temperature2m ?: "°C"
    val windUnit = units?.windSpeed10m ?: "km/h"
    val wind80Unit = units?.windSpeed80m ?: units?.windSpeed10m ?: "km/h"
    val gustUnit = units?.windGusts10m ?: units?.windSpeed10m ?: "km/h"
    val precipUnit = units?.precipitation ?: "mm"
    val snowUnit = units?.snowfall ?: "cm"

    val windows = mutableListOf<GoldenWindow>()
    var currentWindow: GoldenWindow? = null

    for (i in startIdx until endIdx) {
        val rawTemp = MountaineeringHelper.normalizeTemperatureOrNull(
            hourly.temperature2m?.getOrNull(i),
            tempUnit
        )
        val adjTemp = rawTemp?.plus(lapseOffset)
        val rawWind10 = MountaineeringHelper.normalizeWindSpeedOrNull(
            hourly.windSpeed10m?.getOrNull(i),
            windUnit
        )
        val rawWind80Present = hourly.windSpeed80m?.getOrNull(i) != null
        val rawWind80 = MountaineeringHelper.normalizeWindSpeedOrNull(
            hourly.windSpeed80m?.getOrNull(i),
            wind80Unit
        )
        val adjWind10 = rawWind10?.let {
            MountaineeringHelper.adjustWindForAltitudeLayer(it, sourceElev, targetElev, 10.0)
        }
        val adjWind = if (rawWind80Present) {
            // A present-but-corrupt 80m wind stays unknown; never fall back to
            // the 10m wind as if it were a valid 80m observation.
            rawWind80?.let {
                MountaineeringHelper.adjustWindForAltitudeLayer(it, sourceElev, targetElev, 80.0)
            }
        } else {
            adjWind10?.let { MountaineeringHelper.adjustWindWithAltitude(it, 10.0, 80.0) }
        }
        val humidity = MountaineeringHelper.sanitizeHumidityOrNull(
            hourly.relativeHumidity2m?.getOrNull(i)
        )
        val isDay = hourly.isDay?.getOrNull(i)
        val isNight = isDay == 0
        val apparent = MountaineeringHelper.calculateApparentTemperatureOrNull(
            temp = adjTemp,
            windSpeed = adjWind10,
            humidityPct = humidity,
            isNight = isNight
        )
        val precipitation = MountaineeringHelper.normalizePrecipitationOrNull(
            hourly.precipitation?.getOrNull(i),
            precipUnit
        )
        val visibility = MountaineeringHelper.resolveVisibilityMeters(hourly.visibility?.getOrNull(i))

        val cape = MountaineeringHelper.sanitizeCapeOrNull(hourly.cape?.getOrNull(i))
        val cloudCover = MountaineeringHelper.sanitizeCloudCover(hourly.cloudCover?.getOrNull(i))
        val freezingLevel = MountaineeringHelper.validFreezingLevelMeters(
            hourly.freezingLevelHeight?.getOrNull(i)
        )
        // Unknown/corrupt daytime state must not be treated as daylight for UV;
        // isNight only influences wind-chill shading, which stays conservative.
        val rawWeatherCode = hourly.weatherCode?.getOrNull(i)?.takeIf { it in 0..99 }
        val weatherCode = if (rawWeatherCode != null && adjTemp != null) {
            MountaineeringHelper.adjustWeatherCodeForPhase(rawWeatherCode, adjTemp, humidity)
        } else rawWeatherCode

        // تصحیح ارتفاع تندباد نیز مانند سرعت باد — تا هر دو کمیت در تراز صعود
        // مقایسه شوند؛ در غیر این صورت در ترازهای پایینتر، باد relaxed میشد ولی
        // تندباد در سطح قله باقی میماند (ناسازگاری فیزیکی)
        val gustRawPresent = hourly.windGusts10m?.getOrNull(i) != null
        val explicitGust = MountaineeringHelper.normalizeWindSpeedOrNull(
            hourly.windGusts10m?.getOrNull(i),
            gustUnit
        )
        val adjWindGusts = if (gustRawPresent) {
            // Present-but-corrupt gust stays unknown; do not fabricate a
            // derived gust from the sustained wind.
            explicitGust?.let {
                MountaineeringHelper.adjustWindForAltitudeLayer(it, sourceElev, targetElev, 10.0)
            }
        } else {
            (adjWind10 ?: adjWind)?.times(MountaineeringHelper.calculateDynamicGustFactor(cape))
        }

        val lightningRisk = MountaineeringHelper.calculateLightningRisk(
            cape = cape,
            precipitation = precipitation,
            cloudCover = cloudCover,
            freezingLevel = freezingLevel,
            summitElevation = altitude.toDouble(),
            weatherCode = weatherCode,
            lightningPotential = null
        )

        val precipProb = hourly.precipitationProbability?.getOrNull(i)?.takeIf { it in 0..100 }
        val windGusts = adjWindGusts
        val snowfall = MountaineeringHelper.normalizeSnowfallCmOrNull(
            hourly.snowfall?.getOrNull(i),
            snowUnit
        )

        // Dynamic safety thresholds strictly adjusted by summit/target altitude
        val maxWindLimit = if (altitude >= 3800) 28.0 else if (altitude >= 2800) 35.0 else 40.0
        val maxGustLimit = if (altitude >= 3800) 38.0 else if (altitude >= 2800) 45.0 else 50.0
        val minVisLimit = if (altitude >= 3800) 5000.0 else if (altitude >= 2800) 4000.0 else 3000.0
        val minWindChillLimit = if (altitude >= 3800) -25.0 else if (altitude >= 2800) -20.0 else -15.0

        // Zero-tolerance policy for lightning hazard in Golden Window.
        // Missing/corrupt CAPE or freezing level is rejected as unknown by
        // hasRequiredGoldenWindowObservations instead of being certified safe.
        val isLightningSafe = cape != null && freezingLevel != null &&
            lightningRisk <= 5 && cape < 300.0

        // دید افقی: مدلهای غیر HRRR/ICON-D2 گاهی visibility را null برمیگردانند
        // (اسکیل §31: دادهی غایب ≠ دادهی خطرناک). اگر cloud_cover موجود است، از آن
        // بهعنوان شاخص جانبی استفاده میکنیم؛ فقط ابرهای پایینِ متراکم ناپسند تلقی میشوند.
        // اگر visibility موجود است، آستانهی سخت اعمال میشود.
        val isVisSafe = when {
            visibility != null -> visibility >= minVisLimit
            cloudCover != null -> cloudCover < 70.0
            else -> false
        }

        // Professional criteria for Golden Window (ideal summit push) - Worst-case scan per hour
        val isSafe = hasRequiredGoldenWindowObservations(hourly, i, units) &&
                isLightningSafe &&
                adjWind != null && adjWind <= maxWindLimit &&
                windGusts != null && windGusts <= maxGustLimit &&
                isVisSafe &&
                apparent != null && apparent >= minWindChillLimit &&
                precipitation != null && precipitation <= 0.05 &&   // Dry
                snowfall != null && snowfall <= 0.05 &&        // No active snowfall
                precipProb != null && precipProb <= 15 &&        // Low probability of precip
                weatherCode != null && weatherCode in 0..3      // Clear or cloudy only, no fog/rain/snow

        val timeString = hourly.time.getOrNull(i).orEmpty()
        val parsedHourText = parseGoldenHourMinute(timeString)
        val formattedHourText = parsedHourText
            ?.let { "\u200E" + PersianDateHelper.formatToPersianDigits(it) }
            ?: "نامشخص"

        val parsedNextHourText = parseGoldenHourMinute(hourly.time.getOrNull(i + 1))
        val currentHourValue = parsedHourText?.substringBefore(":")?.toIntOrNull()
        val nextHourText = if (parsedHourText == null || currentHourValue == null) {
            "نامشخص"
        } else {
            when {
                currentHourValue == 23 -> "24:00"
                parsedNextHourText != null -> if (parsedNextHourText == "00:00") "24:00" else parsedNextHourText
                // A missing/malformed next-hour timestamp cannot be replaced
                // by a fabricated clock label derived from the current hour.
                else -> "نامشخص"
            }
        }
        val formattedNextHourText = if (nextHourText == "نامشخص") {
            nextHourText
        } else {
            "\u200E" + PersianDateHelper.formatToPersianDigits(nextHourText)
        }

        if (isSafe) {
            if (currentWindow == null) {
                currentWindow = GoldenWindow(
                    startHour = i,
                    endHour = i,
                    startTime = formattedHourText,
                    endTime = formattedNextHourText,
                    durationHours = 1,
                    durationMinutes = 60,
                    startRawTime = timeString,   // افزودن فیلد جدید برای تشخیص روز
                    endRawTime = timeString      // افزودن فیلد جدید برای تشخیص روز
                )
            } else {
                currentWindow = currentWindow.copy(
                    endHour = i,
                    endTime = formattedNextHourText,
                    durationHours = currentWindow.durationHours + 1,
                    durationMinutes = (currentWindow.durationHours + 1) * 60,
                    endRawTime = timeString
                )
            }
        } else {
            if (currentWindow != null) {
                windows.add(currentWindow)
                currentWindow = null
            }
        }
    }

    if (currentWindow != null) {
        windows.add(currentWindow)
    }

    return windows
}

fun getActiveHoursForDate(
    targetDate: String, // "yyyy-MM-dd"
    startRaw: String,   // "yyyy-MM-ddTHH:mm"
    endRaw: String      // "yyyy-MM-ddTHH:mm"
): Pair<Int, Int>? { // returns Pair(startHour, endHour) in 0..23 range, or null if no overlap
    try {
        val sDate = startRaw.substringBefore("T")
        val sHour = startRaw.substringAfter("T").substringBefore(":").toInt()
        val eDate = endRaw.substringBefore("T")
        val eHour = endRaw.substringAfter("T").substringBefore(":").toInt()
        
        if (targetDate < sDate || targetDate > eDate) {
            return null // No overlap with this calendar day
        }
        
        val hStart = if (targetDate == sDate) sHour else 0
        val hEnd = if (targetDate == eDate) eHour else 23
        
        return Pair(hStart, hEnd)
    } catch (e: Exception) {
        return null
    }
}

@Composable
fun DayTimelineBar(
    windows: List<GoldenWindow>,
    statusLevel: RiskLevel?,
    currentHour: Float = -1f,
    targetDate: String = "",
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.isDark
    val statusTone = RiskPalette.tone(statusLevel, isDark)
    val trackBg = statusTone.track
    val accentColor = getAccentColor()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    
    Canvas(modifier = modifier.height(10.dp)) {
        val width = size.width
        val height = size.height
        val strokeWidth = height
        
        // Draw background track
        drawLine(
            color = trackBg,
            start = Offset(strokeWidth / 2, height / 2),
            end = Offset(width - strokeWidth / 2, height / 2),
            strokeWidth = strokeWidth,
            cap = androidx.compose.ui.graphics.StrokeCap.Round
        )
        
        // Draw each golden window segment
        windows.forEach { window ->
            val activeHours = if (targetDate.isNotEmpty() && window.startRawTime.isNotEmpty() && window.endRawTime.isNotEmpty()) {
                getActiveHoursForDate(targetDate, window.startRawTime, window.endRawTime)
            } else {
                val hStart = window.startRawTime
                    .substringAfter("T", "")
                    .substringBefore(":")
                    .toIntOrNull()
                    ?.takeIf { it in 0..23 }
                val hEnd = window.endRawTime
                    .substringAfter("T", "")
                    .substringBefore(":")
                    .toIntOrNull()
                    ?.takeIf { it in 0..23 }
                if (hStart != null && hEnd != null) Pair(hStart, hEnd) else null
            }
            
            if (activeHours != null) {
                val (hStart, hEnd) = activeHours
                
                // Map 0..24 range to coordinates
                val startRatio = hStart / 24f
                val endRatio = (hEnd + 1).coerceAtMost(24) / 24f
                
                val rawStartX = if (isRtl) (1f - endRatio) * width else startRatio * width
                val rawEndX = if (isRtl) (1f - startRatio) * width else endRatio * width
                
                val startClamped = rawStartX.coerceIn(strokeWidth / 2, width - strokeWidth / 2)
                val endClamped = rawEndX.coerceIn(strokeWidth / 2, width - strokeWidth / 2)
                
                if (endClamped > startClamped) {
                    drawLine(
                        color = statusTone.tint,
                        start = Offset(startClamped, height / 2),
                        end = Offset(endClamped, height / 2),
                        strokeWidth = strokeWidth,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round
                    )
                }
            }
        }

        // Draw current hour indicator (glowing circular pin indicator on the timeline)
        if (currentHour >= 0f) {
            val currentRatio = (currentHour / 24f).coerceIn(0f, 1f)
            val currentX = if (isRtl) (1f - currentRatio) * width else currentRatio * width
            val clampedX = currentX.coerceIn(strokeWidth / 2, width - strokeWidth / 2)
            
            // Glowing outer ring
            drawCircle(
                color = if (isDark) Color.White.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.12f),
                radius = 6.dp.toPx(),
                center = Offset(clampedX, height / 2)
            )
            // Inner core background
            drawCircle(
                color = if (isDark) Color(0xFF0C1118) else Color.White,
                radius = 4.dp.toPx(),
                center = Offset(clampedX, height / 2)
            )
            // Center indicator dot
            drawCircle(
                color = accentColor,
                radius = 2.dp.toPx(),
                center = Offset(clampedX, height / 2)
            )
        }
    }
}

@Composable
fun DayGoldenSummary(
    dayLabel: String,
    windows: List<GoldenWindow>,
    isToday: Boolean = false,
    isBestDay: Boolean = false,
    currentHour: Float = -1f,
    dateSubtext: String? = null,
    dateStr: String = "",
    hasUsableData: Boolean = true
) {
    var isExpanded by remember { mutableStateOf(false) }
    val totalSafeHours = windows.sumOf { it.durationHours }
    val isDark = MaterialTheme.colorScheme.background.isDark
    
    val summaryLevel = if (hasUsableData) RiskPolicy.goldenWindow(totalSafeHours) else null
    val statusColor = RiskPalette.tint(summaryLevel, isDark)

    val animatedBgColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (isExpanded) {
            if (isDark) Color.White.copy(alpha = 0.03f) else Color.Black.copy(alpha = 0.02f)
        } else {
            Color.Transparent
        },
        label = "summary_card_bg"
    )

    val rotationAngle by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        label = "chevron_rotation"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(animatedBgColor)
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null
            ) { isExpanded = !isExpanded }
            .padding(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 1. Day Label Column (Reduced from 64.dp to 54.dp to maximize timeline width)
            Column(
                modifier = Modifier.width(54.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = dayLabel,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.5.sp,
                        color = getTextColor()
                    )
                    if (isBestDay) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = "بهترین روز",
                            tint = if (isDark) Color(0xFFFFD700) else Color(0xFFD97706),
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                if (isToday) {
                    val timeSubtext = if (currentHour >= 0f) {
                        val hr = currentHour.toInt()
                        val mn = ((currentHour % 1f) * 60f).toInt().coerceIn(0, 59)
                        val timeStr = String.format(java.util.Locale.US, "%02d:%02d", hr, mn)
                        "ساعت \u200E${PersianDateHelper.formatToPersianDigits(timeStr)}"
                    } else {
                        "امروز"
                    }
                    Text(
                        text = timeSubtext,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = getTextColor(0.5f)
                    )
                } else {
                    val subtext = dateSubtext ?: if (isBestDay) "بهترین روز" else null
                    if (subtext != null) {
                        Text(
                            text = subtext,
                            fontSize = 8.sp,
                            fontWeight = if (isBestDay) FontWeight.Bold else FontWeight.Medium,
                            color = if (isBestDay) (if (isDark) Color(0xFFFFD700) else Color(0xFFD97706)) else getTextColor(0.5f)
                        )
                    }
                }
            }
            
            Spacer(modifier = Modifier.width(10.dp))
            
            // 2. Timeline Bar in the center (Forced LTR for consistent progress visualization)
            // Weight(1f) automatically grabs all available extra horizontal space, making it much wider/longer
            androidx.compose.runtime.CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Ltr
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    DayTimelineBar(
                        windows = windows,
                        statusLevel = summaryLevel,
                        currentHour = if (isToday) currentHour else -1f,
                        targetDate = dateStr,
                        modifier = Modifier.fillMaxWidth()
                    )
                    
                    Spacer(modifier = Modifier.height(4.dp))
                    
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "\u200E۰۰:۰۰",
                            fontSize = 7.5.sp,
                            color = getTextColor(0.35f)
                        )
                        Text(text = "\u200E۱۲:۰۰", fontSize = 7.5.sp, color = getTextColor(0.35f))
                        Text(
                            text = "\u200E۲۴:۰۰",
                            fontSize = 7.5.sp,
                            color = getTextColor(0.35f)
                        )
                    }
                }
            }
            
            Spacer(modifier = Modifier.width(10.dp))
            
            // 3. Info Column on the right (Reduced from 110.dp to 84.dp to maximize timeline width)
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier.width(84.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(statusColor)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    val safeHoursText = when {
                        !hasUsableData -> "داده ناکافی"
                        totalSafeHours > 0 -> "\u200E${PersianDateHelper.formatToPersianDigits(totalSafeHours)} ساعت"
                        else -> "غیر ایمن"
                    }
                    Text(
                        text = safeHoursText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "نمایش جزئیات",
                        tint = statusColor,
                        modifier = Modifier
                            .size(16.dp)
                            .rotate(rotationAngle)
                    )
                }
            }
        }

        // Expanded details (interactive tooltip)
        androidx.compose.animation.AnimatedVisibility(
            visible = isExpanded,
            enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .background(
                        if (isDark) Color.White.copy(alpha = 0.03f) else Color.Black.copy(alpha = 0.02f),
                        RoundedCornerShape(12.dp)
                    )
                    .border(
                        1.dp,
                        if (isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.05f),
                        RoundedCornerShape(12.dp)
                    )
                    .padding(12.dp)
            ) {
                Text(
                    text = "🔍 جزئیات بازه صعود ایمن:",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = getAccentColor()
                )
                
                Spacer(modifier = Modifier.height(6.dp))
                
                if (windows.isEmpty()) {
                    if (hasUsableData) {
                        Text(
                            text = "⚠️ هیچ بازه ایمنی در این روز یافت نشد. شرایط جوی قله شامل سرعت باد، صاعقه یا دید افقی در وضعیت بحرانی قرار دارد. صعود به هیچ عنوان توصیه نمی‌شود.",
                            fontSize = 9.sp,
                            lineHeight = 14.sp,
                            color = RiskPalette.tint(RiskLevel.DANGER, isDark)
                        )
                    } else {
                        Text(
                            text = "دادهٔ ساعتی کافی برای این روز در دسترس نیست؛ وضعیت این روز نامشخص است و نه ایمن و نه پرخطر ارزیابی می‌شود.",
                            fontSize = 9.sp,
                            lineHeight = 14.sp,
                            color = RiskPalette.tint(null, isDark)
                        )
                    }
                } else {
                    windows.forEach { window ->
                        val startDay = window.startRawTime.substringBefore("T")
                        val endDay = window.endRawTime.substringBefore("T")
                        val isSameDay = startDay == endDay
                        val daySuffix = if (isSameDay) "" else " (روز بعد)"
                        
                        Text(
                            text = "🔹 از ساعت \u200E${window.startTime} تا \u200E${window.endTime}$daySuffix (\u200E${window.formattedDuration} مداوم)",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = getTextColor()
                        )
                    }
                    
                    Spacer(modifier = Modifier.height(6.dp))
                    
                    val tipText = when (summaryLevel ?: RiskLevel.DANGER) {
                        RiskLevel.SAFE -> "🟢 شرایط فوق‌العاده پایدار: پنجره طولانی‌مدت برای برنامه‌ریزی صعودهای سنگین و هم‌هوایی بدون عجله بسیار مناسب است."
                        RiskLevel.CAUTION -> "🟡 پنجره صعود محدود: شرایط جوی فقط برای چند ساعت پایدار است. پیشنهاد می‌شود به صعود سبکبار (Fast & Light) و کوتاه بسنده کنید."
                        RiskLevel.DANGER -> "🔴 شرایط بسیار حساس: بازه زمانی صعود به شدت کوتاه است. فقط برای جابه‌جایی‌های جزئی بین کمپ‌ها یا کوهپیمایی ارتفاع پایین مناسب است."
                    }
                    
                    Text(
                        text = tipText,
                        fontSize = 9.sp,
                        lineHeight = 14.sp,
                        color = getTextColor(0.7f)
                    )
                }
                
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "💡 جهت بستن جزئیات، دوباره روی کارت ضربه بزنید.",
                    fontSize = 8.sp,
                    color = getTextColor(0.4f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

internal enum class HeroAlertLevel { SAFE, CAUTION, DANGER }

internal fun RiskLevel.toHeroAlertLevel(): HeroAlertLevel = when (this) {
    RiskLevel.SAFE -> HeroAlertLevel.SAFE
    RiskLevel.CAUTION -> HeroAlertLevel.CAUTION
    RiskLevel.DANGER -> HeroAlertLevel.DANGER
}

/**
 * Per-metric risk breakdown behind the hero safety banner.
 *
 * Every threshold comes from the central [RiskPolicy] and the overall level is
 * produced by [RiskAggregation], so the hero banner can never disagree with the
 * gauges, hourly cards or daily cards for the same altitude.
 */
internal data class HeroAlertAssessment(
    val wind: RiskLevel,
    val gusts: RiskLevel,
    val cold: RiskLevel,
    val heat: RiskLevel,
    val oxygen: RiskLevel,
    val precipitation: RiskLevel?,
    val thunder: RiskLevel
) {
    val windLevel: RiskLevel
        get() = RiskAggregation.worstOf(wind, gusts) ?: RiskLevel.SAFE
    val thermalLevel: RiskLevel
        get() = RiskAggregation.worstOf(cold, heat) ?: RiskLevel.SAFE

    val reasons: List<RiskReason> = buildList {
        add(RiskReason(RiskMetric.WIND, if (wind.severity >= gusts.severity) wind else gusts))
        add(RiskReason(RiskMetric.TEMPERATURE, if (cold.severity >= heat.severity) cold else heat))
        add(RiskReason(RiskMetric.OXYGEN, oxygen))
        precipitation?.let { add(RiskReason(RiskMetric.PRECIPITATION, it)) }
        add(RiskReason(RiskMetric.THUNDER, thunder))
    }

    val assessment: RiskAssessment = RiskAggregation.assess(reasons)

    val riskLevel: RiskLevel get() = assessment.level
    val level: HeroAlertLevel get() = riskLevel.toHeroAlertLevel()
}

/**
 * Evaluates the hero alert from the raw altitude-adjusted conditions using the
 * centralized risk policy. Kept pure so it can be unit-tested without Compose.
 */
internal fun evaluateHeroAlert(
    windSpeed: Double,
    windGusts: Double,
    apparentTemp: Double,
    airTemp: Double,
    oxygenPct: Double,
    precipitationProbability: Int?,
    weatherCode: Int,
    altitudeM: Int
): HeroAlertAssessment {
    val wind = RiskPolicy.windSpeed(windSpeed, altitudeM)
    val gusts = RiskPolicy.windGust(windGusts, altitudeM)
    val cold = RiskPolicy.cold(airTemp, apparentTemp)
    val heat = RiskPolicy.heat(airTemp, apparentTemp)
    val oxygen = RiskPolicy.oxygen(oxygenPct)
    val precipitation = precipitationProbability?.let { RiskPolicy.precipitation(it, 0.0) }
    val thunder = RiskPolicy.thunder(weatherCode)
    return HeroAlertAssessment(
        wind = wind,
        gusts = gusts,
        cold = cold,
        heat = heat,
        oxygen = oxygen,
        precipitation = precipitation,
        thunder = thunder
    )
}

/**
 * Resolves a single, always-visible hero status from the current altitude-adjusted
 * conditions. Keeping the status space permanent prevents layout jumps while the
 * user switches between altitude steps.
 */
internal fun resolveHeroAlertLevel(
    windSpeed: Double,
    windGusts: Double,
    apparentTemp: Double,
    airTemp: Double,
    oxygenPct: Double,
    precipitationProbability: Int? = null,
    weatherCode: Int = 0,
    altitudeM: Int
): HeroAlertLevel = evaluateHeroAlert(
    windSpeed = windSpeed,
    windGusts = windGusts,
    apparentTemp = apparentTemp,
    airTemp = airTemp,
    oxygenPct = oxygenPct,
    precipitationProbability = precipitationProbability,
    weatherCode = weatherCode,
    altitudeM = altitudeM
).level

/** Observation timestamp freshness shown by the hero badge. */
internal enum class HeroObservationFreshness { LIVE, DELAYED, UNKNOWN }

internal fun resolveHeroObservationFreshness(
    currentTime: String?,
    utcOffsetSeconds: Int?,
    nowMillis: Long
): HeroObservationFreshness {
    val raw = currentTime?.trim()
    if (raw.isNullOrEmpty()) return HeroObservationFreshness.UNKNOWN
    if (utcOffsetSeconds == null) return HeroObservationFreshness.UNKNOWN
    return try {
        val localDateTime = java.time.LocalDateTime.parse(
            raw,
            java.time.format.DateTimeFormatter.ISO_LOCAL_DATE_TIME
        )
        val offset = java.time.ZoneOffset.ofTotalSeconds(utcOffsetSeconds)
        val instant = localDateTime.toInstant(offset)
        val diffMinutes = kotlin.math.abs(nowMillis - instant.toEpochMilli()) / (1000 * 60)
        if (diffMinutes <= 35) HeroObservationFreshness.LIVE else HeroObservationFreshness.DELAYED
    } catch (e: Exception) {
        HeroObservationFreshness.UNKNOWN
    }
}

/**
 * Shared hero pressure resolver: valid adjusted pressure wins, otherwise a
 * valid station pressure + temperature (hypsometric) or QNH is used. Missing
 * or corrupt observations stay `null` instead of fabricating ISA pressure.
 */
internal fun resolveHeroPressureHpa(
    adjustedPressureHpa: Double?,
    current: CurrentWeather?,
    mountainAltitudeM: Int,
    targetAltitudeM: Int,
    baseTempC: Double?,
    targetTempC: Double?
): Double? {
    MountaineeringHelper.validPressureHpa(adjustedPressureHpa)?.let { return it }
    val cur = current ?: return null
    val surface = MountaineeringHelper.validPressureHpa(cur.surfacePressure)
    val qnh = MountaineeringHelper.validPressureHpa(cur.pressureMsl)
    return when {
        surface != null && targetAltitudeM == mountainAltitudeM -> surface
        surface != null && baseTempC != null && baseTempC.isFinite() ->
            MountaineeringHelper.calculateBarometricPressure(
                basePressure = surface,
                baseTemp = baseTempC,
                baseAltitude = mountainAltitudeM.toDouble(),
                targetAltitude = targetAltitudeM.toDouble(),
                targetTemp = targetTempC,
                qnh = qnh ?: 1013.25
            ).let { MountaineeringHelper.validPressureHpa(it) }
        qnh != null -> MountaineeringHelper.calculateBarometricPressure(
            basePressure = null,
            baseTemp = baseTempC?.takeIf { it.isFinite() } ?: 15.0, // unused on the QNH-only branch
            baseAltitude = mountainAltitudeM.toDouble(),
            targetAltitude = targetAltitudeM.toDouble(),
            targetTemp = targetTempC,
            qnh = qnh
        ).let { MountaineeringHelper.validPressureHpa(it) }
        else -> null
    }
}

/**
 * Shared hero humidity resolver: valid adjusted humidity wins, otherwise the
 * base humidity is scaled only when every required observation is available.
 */
internal fun resolveHeroHumidityPct(
    adjustedHumidityPct: Double?,
    current: CurrentWeather?,
    mountainAltitudeM: Int,
    targetAltitudeM: Int,
    baseTempC: Double?,
    targetTempC: Double?,
    targetPressureHpa: Double?
): Double? {
    MountaineeringHelper.sanitizeHumidityOrNull(adjustedHumidityPct)?.let { return it }
    val baseHumidity = MountaineeringHelper.sanitizeHumidityOrNull(current?.relativeHumidity2m)
        ?: return null
    if (targetAltitudeM == mountainAltitudeM) return baseHumidity
    val bTemp = baseTempC?.takeIf { it.isFinite() } ?: return null
    val tTemp = targetTempC?.takeIf { it.isFinite() } ?: return null
    val targetPressure = MountaineeringHelper.validPressureHpa(targetPressureHpa) ?: return null
    val basePressure = resolveHeroPressureHpa(
        adjustedPressureHpa = null,
        current = current,
        mountainAltitudeM = mountainAltitudeM,
        targetAltitudeM = mountainAltitudeM,
        baseTempC = bTemp,
        targetTempC = bTemp
    ) ?: return null
    return MountaineeringHelper.adjustHumidityWithAltitude(
        baseHumidity = baseHumidity,
        baseTemp = bTemp,
        basePressure = basePressure,
        targetTemp = tTemp,
        targetPressure = targetPressure
    )
}

/**
 * Unknown-aware hero risk assessment. Nullable metric levels distinguish
 * missing/corrupt observations from SAFE; the overall level is `null` when
 * critical observations are incomplete and no known hazard overrides it.
 */
internal data class HeroConditionsAssessment(
    val wind: RiskLevel?,
    val gusts: RiskLevel?,
    val cold: RiskLevel?,
    val heat: RiskLevel?,
    val oxygen: RiskLevel?,
    val precipitation: RiskLevel?,
    val thunder: RiskLevel?,
    val missingCriticalMetrics: List<RiskMetric>
) {
    val windLevel: RiskLevel? get() = RiskAggregation.worstOf(wind, gusts)
    val thermalLevel: RiskLevel? get() = RiskAggregation.worstOf(cold, heat)

    val reasons: List<RiskReason> = buildList {
        windLevel?.let { add(RiskReason(RiskMetric.WIND, it)) }
        thermalLevel?.let { add(RiskReason(RiskMetric.TEMPERATURE, it)) }
        oxygen?.let { add(RiskReason(RiskMetric.OXYGEN, it)) }
        precipitation?.let { add(RiskReason(RiskMetric.PRECIPITATION, it)) }
        thunder?.let { add(RiskReason(RiskMetric.THUNDER, it)) }
    }

    val assessment: RiskAssessment get() = RiskAggregation.assess(reasons)

    val riskLevel: RiskLevel?
        get() {
            val worstKnown = RiskAggregation.worstOf(
                wind, gusts, cold, heat, oxygen, precipitation, thunder
            ) ?: return null
            return if (worstKnown == RiskLevel.SAFE && missingCriticalMetrics.isNotEmpty()) {
                null
            } else {
                worstKnown
            }
        }

    val level: HeroAlertLevel? get() = riskLevel?.toHeroAlertLevel()
}

internal fun evaluateHeroConditions(
    windSpeed: Double?,
    windGusts: Double?,
    apparentTemp: Double?,
    airTemp: Double?,
    oxygenPct: Double?,
    precipitationProbability: Int?,
    weatherCode: Int?,
    altitudeM: Int
): HeroConditionsAssessment {
    val wind = RiskPolicy.windSpeedOrNull(windSpeed, altitudeM)
    val gusts = RiskPolicy.windGustOrNull(windGusts, altitudeM)
    val cold = RiskPolicy.coldOrNull(airTemp, apparentTemp)
    val heat = RiskPolicy.heatOrNull(airTemp, apparentTemp)
    val oxygen = RiskPolicy.oxygenOrNull(oxygenPct)
    val precipitation = RiskPolicy.precipitationProbabilityOrNull(precipitationProbability)
    val thunder = RiskPolicy.thunderOrNull(weatherCode)

    fun validTempC(value: Double?): Boolean =
        value != null && value.isFinite() && value >= -90.0 && value <= 60.0

    val missingCritical = buildList {
        if (wind == null || gusts == null) add(RiskMetric.WIND)
        if (!validTempC(airTemp) || !validTempC(apparentTemp)) add(RiskMetric.TEMPERATURE)
        if (oxygen == null) add(RiskMetric.OXYGEN)
        if (precipitation == null) add(RiskMetric.PRECIPITATION)
        if (thunder == null) add(RiskMetric.THUNDER)
    }.distinct()

    return HeroConditionsAssessment(
        wind = wind,
        gusts = gusts,
        cold = cold,
        heat = heat,
        oxygen = oxygen,
        precipitation = precipitation,
        thunder = thunder,
        missingCriticalMetrics = missingCritical
    )
}

@Composable
private fun HeroMetricItem(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    value: String,
    color: Color,
    mutedColor: Color,
    unit: String? = null
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color.copy(alpha = 0.9f),
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = mutedColor,
                maxLines = 1
            )
        }
        Spacer(modifier = Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                fontSize = 17.sp,
                fontWeight = FontWeight.Black,
                color = color,
                maxLines = 1
            )
            if (unit != null) {
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = unit,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = mutedColor,
                    modifier = Modifier.padding(bottom = 2.dp),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun MountainHeroCard(
    mountain: MountainEntity,
    selectedAltitude: Int?,
    lastUpdatedTime: String,
    weather: WeatherResponse,
    pinnedCount: Int,
    isPremium: Boolean,
    isOffline: Boolean = false,
    isRefreshing: Boolean = false,
    minuteTick: Long = 0L,
    onAltitudeSelected: (Int) -> Unit,
    onChangeClick: () -> Unit,
    onPinToggle: () -> Unit,
    onRefreshClick: () -> Unit,
    onBillingTrigger: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.isDark

    val infiniteTransition = rememberInfiniteTransition(label = "hero_refresh_anim")
    val rotationAngle by if (isRefreshing) {
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "spin"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    val favoriteScale by animateFloatAsState(
        targetValue = if (mountain.isPinned) 1.25f else 1.0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "favorite_scale"
    )

    // Shared minute clock (passed from HomeScreenContent) — drives the live
    // "peak local time" readout and the nowcast/forecast badge without this
    // card running its own timer.
    val tick = minuteTick
    val peakLocalTimeText = remember(mountain, tick, weather.utcOffsetSeconds) {
        try {
            // Prefer the DST-aware offset from the Open-Meteo API response; fall back to standard-time estimate.
            val peakOffsetHours = com.example.ui.util.AstronomicalCalculator.resolvePeakOffset(
                apiUtcOffsetSeconds = weather.utcOffsetSeconds,
                name = mountain.name,
                latitude = mountain.latitude,
                longitude = mountain.longitude
            )
            val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
            val currentUTC = cal.get(java.util.Calendar.HOUR_OF_DAY) + cal.get(java.util.Calendar.MINUTE) / 60.0
            val localHour = (currentUTC + peakOffsetHours + 24.0) % 24.0
            val formatted = com.example.ui.util.AstronomicalCalculator.formatFractionalHour(localHour)
            PersianDateHelper.formatToPersianDigits(formatted)
        } catch (e: Exception) {
            "خطا در محاسبه ساعت"
        }
    }
    val activeAltitude = selectedAltitude ?: mountain.altitude
    val current = weather.current
    val tempUnit = weather.hourlyUnits?.temperature2m ?: "°C"
    val windUnit = weather.hourlyUnits?.windSpeed10m ?: "km/h"
    val wind80Unit = weather.hourlyUnits?.windSpeed80m ?: windUnit
    val gustUnit = weather.hourlyUnits?.windGusts10m ?: windUnit
    val snowUnit = weather.hourlyUnits?.snowfall ?: "cm"
    // Open-Meteo hourly.time starts at 00:00 today (timezone=auto), so firstOrNull() would be
    // midnight's wind — NOT the current hour. Per the array-alignment rule (hourly.time[i] ↔
    // hourly.windSpeed10m[i]), resolve the index that matches current.time first.
    val hourlyCurrentIdx = remember(weather.current, weather.hourly, weather.utcOffsetSeconds) {
        val cur = weather.current
        val hourly = weather.hourly
        if (cur != null && hourly != null && hourly.time.isNotEmpty()) {
            // Open-Meteo skill §11/§19: prefer the response's own utc_offset_seconds
            // metadata over any timezone guessing when resolving the hourly index.
            MountaineeringHelper.findHourlyIndexForCurrent(
                current = cur,
                hourly = hourly,
                utcOffsetSeconds = weather.utcOffsetSeconds
            )
        } else {
            -1
        }
    }
    val peakTempC: Double? = remember(current, weather.hourly, hourlyCurrentIdx, tempUnit) {
        current?.let {
            MountaineeringHelper.normalizeTemperatureOrNull(it.temperature2m, tempUnit)
        } ?: weather.hourly?.temperature2m?.getOrNull(hourlyCurrentIdx)?.let {
            MountaineeringHelper.normalizeTemperatureOrNull(it, tempUnit)
        }
    }
    val rawWind10m: Double? = current?.let {
        MountaineeringHelper.normalizeWindSpeedOrNull(it.windSpeed10m, windUnit)
    }
    val rawWind80m: Double? = when {
        current?.windSpeed80m != null ->
            MountaineeringHelper.normalizeWindSpeedOrNull(current.windSpeed80m, wind80Unit)
        rawWind10m != null ->
            MountaineeringHelper.adjustWindWithAltitude(rawWind10m, 10.0, 80.0)
        else -> null
    }
    val hourlyWindFallback: Double? = remember(hourlyCurrentIdx, weather.hourly, windUnit) {
        val windArr = weather.hourly?.windSpeed10m
        if (hourlyCurrentIdx >= 0 && windArr != null && hourlyCurrentIdx in windArr.indices) {
            MountaineeringHelper.normalizeWindSpeedOrNull(windArr.getOrNull(hourlyCurrentIdx), windUnit)
        } else {
            null
        }
    }
    val baseWind10m: Double? = when {
        rawWind10m != null && rawWind10m > 0.0 -> rawWind10m
        hourlyWindFallback != null && hourlyWindFallback > 0.0 -> hourlyWindFallback
        else -> rawWind10m ?: hourlyWindFallback
    }
    val peakWind80m: Double? = listOfNotNull(rawWind80m, baseWind10m).maxOrNull()
    val baseGusts10m: Double? = when {
        // An explicit corrupt gust stays unknown; only absent gust data derives
        // from a valid wind observation.
        current?.windGusts10m != null ->
            MountaineeringHelper.normalizeWindSpeedOrNull(current.windGusts10m, gustUnit)
        else -> baseWind10m?.times(
            MountaineeringHelper.calculateDynamicGustFactor(
                MountaineeringHelper.sanitizeCapeOrNull(current?.cape)
            )
        )
    }

    // 4. Nowcast vs Forecast Badge (Validation of observational timestamp vs current time)
    // current.time is in the PEAK'S LOCAL time (timezone=auto). Convert it to a UTC instant using
    // the response's utc_offset_seconds before comparing with the device's UTC wall clock.
    val observationFreshness = remember(weather.current?.time, weather.utcOffsetSeconds, tick) {
        resolveHeroObservationFreshness(
            currentTime = weather.current?.time,
            utcOffsetSeconds = weather.utcOffsetSeconds,
            nowMillis = System.currentTimeMillis()
        )
    }

    val rawFreezingLevelHeight = current?.freezingLevelHeight
    val freezingLevelHeight: Double? = remember(current, mountain.altitude, peakTempC) {
        if (rawFreezingLevelHeight != null) {
            // A present-but-corrupt freezing level stays unknown; only an
            // absent observation may be estimated from the valid temperature.
            MountaineeringHelper.validFreezingLevelMeters(rawFreezingLevelHeight)
        } else {
            peakTempC?.let {
                MountaineeringHelper.estimateFreezingLevelOrNull(
                    temp = it,
                    baseAltitude = mountain.altitude
                )?.toDouble()
            }
        }
    }

    val activeAdjustedCurrent = remember(
        current,
        weather.hourly,
        mountain.altitude,
        activeAltitude,
        mountain.name,
        mountain.latitude,
        mountain.longitude,
        weather.utcOffsetSeconds,
        weather.hourlyUnits
    ) {
        current?.let {
            MountaineeringHelper.createAdjustedCurrentWeatherForAltitude(
                cur = it,
                hourly = weather.hourly,
                mountainAltitude = mountain.altitude,
                targetAltitude = activeAltitude,
                mountainName = mountain.name,
                lat = mountain.latitude,
                lon = mountain.longitude,
                apiUtcOffsetSeconds = weather.utcOffsetSeconds,
                units = weather.hourlyUnits
            )
        }
    }

    // 1 & 2. Linear Altitude Interpolation with Worst-Case Safety Locking
    // Environmental Lapse Rate (0.0065°C/m) + Conservative Hypothermia Protection Lock
    val activeTemp: Double? = remember(activeAdjustedCurrent, mountain.altitude, activeAltitude, peakTempC, tempUnit) {
        activeAdjustedCurrent?.let {
            MountaineeringHelper.normalizeTemperatureOrNull(it.temperature2m, tempUnit)
        } ?: peakTempC?.let { peakTemp ->
            val activeDiff = mountain.altitude - activeAltitude
            val interpolatedTemp = peakTemp + (activeDiff * 0.0065)
            if (!interpolatedTemp.isFinite()) null
            else if (activeAltitude > mountain.altitude) minOf(interpolatedTemp, peakTemp)
            else interpolatedTemp
        }
    }

    // 3-hour precipitation outlook for the selected altitude (free feature, within the
    // 6-hour free window; snow/rain phase is adjusted by the active altitude).
    val precipitationOutlook = remember(
        weather.hourly,
        hourlyCurrentIdx,
        current?.time,
        current?.weatherCode,
        current?.temperature2m,
        current?.snowfall,
        mountain.altitude,
        activeAltitude,
        activeTemp,
        snowUnit
    ) {
        resolvePrecipitationOutlook(
            hourly = weather.hourly,
            index = hourlyCurrentIdx,
            fallbackWeatherCode = current?.let {
                WeatherCodeHelper.normalizeWeatherCode(it.weatherCode)
            } ?: WeatherCodeHelper.UNKNOWN_CODE,
            fallbackTemperatureC = if (current != null) activeTemp else null,
            fallbackSnowfallCm = current?.snowfall,
            temperatureOffsetC = (mountain.altitude - activeAltitude) * 0.0065,
            hours = 3,
            currentHourWeatherCode = current?.weatherCode,
            currentHourTemperatureC = if (current != null) activeTemp else null,
            snowfallUnit = snowUnit
        )
    }

    // Shared altitude model: hero readout uses the same relative-layer wind/gust,
    // lapse temperature, pressure and apparent-temperature core as the safety engine.
    val activeWind: Double? = remember(
        activeAdjustedCurrent,
        peakWind80m,
        baseWind10m,
        mountain.altitude,
        activeAltitude,
        windUnit,
        wind80Unit
    ) {
        val explicitWind80Present = current?.windSpeed80m != null
        val adjusted80 = MountaineeringHelper.normalizeWindSpeedOrNull(
            activeAdjustedCurrent?.windSpeed80m,
            wind80Unit
        )
        val adjusted10 = MountaineeringHelper.normalizeWindSpeedOrNull(
            activeAdjustedCurrent?.windSpeed10m,
            windUnit
        )
        when {
            activeAdjustedCurrent != null && adjusted80 != null -> adjusted80
            // Present-but-corrupt 80m wind stays unknown; do not re-derive it
            // from the 10m wind.
            explicitWind80Present -> null
            activeAdjustedCurrent != null && adjusted10 != null ->
                MountaineeringHelper.adjustWindWithAltitude(adjusted10, 10.0, 80.0)
            peakWind80m != null -> {
                val calculatedWind = MountaineeringHelper.adjustWindWithAltitude(
                    referenceWind = peakWind80m,
                    referenceElevation = mountain.altitude.toDouble(),
                    targetAltitude = activeAltitude.toDouble(),
                    alpha = null
                )
                baseWind10m?.let { maxOf(calculatedWind, it) } ?: calculatedWind
            }
            else -> null
        }
    }

    val activeGusts: Double? = remember(
        activeAdjustedCurrent,
        baseGusts10m,
        current?.cape,
        mountain.altitude,
        activeAltitude,
        activeWind,
        gustUnit
    ) {
        val explicitGustPresent = current?.windGusts10m != null
        val adjustedGust = MountaineeringHelper.normalizeWindSpeedOrNull(
            activeAdjustedCurrent?.windGusts10m,
            gustUnit
        )
        if (activeAdjustedCurrent != null && adjustedGust != null) {
            adjustedGust
        } else if (explicitGustPresent) {
            // A present-but-corrupt explicit gust stays unknown; never replace
            // it with a wind-derived estimate.
            null
        } else {
            // Power-law altitude scaling from the summit gust — same model as the wind,
            // so gusts DO decrease on the lower slopes instead of staying pinned to the summit value.
            val calculatedGusts = baseGusts10m?.let { baseGust ->
                MountaineeringHelper.adjustWindWithAltitude(
                    referenceWind = baseGust,
                    referenceElevation = mountain.altitude.toDouble(),
                    targetAltitude = activeAltitude.toDouble(),
                    alpha = null
                )
            }
            val windComponent = activeWind?.times(
                MountaineeringHelper.calculateDynamicGustFactor(
                    MountaineeringHelper.sanitizeCapeOrNull(current?.cape)
                )
            )
            when {
                // No summit-value floor here. Only enforce the physical invariant that a gust is
                // never weaker than the CAPE-scaled local wind (which itself already varies by altitude).
                calculatedGusts != null && windComponent != null -> maxOf(calculatedGusts, windComponent)
                calculatedGusts != null -> calculatedGusts
                else -> null
            }
        }
    }

    val activePressure: Double? = remember(
        activeAdjustedCurrent,
        current,
        mountain.altitude,
        activeAltitude,
        peakTempC,
        activeTemp
    ) {
        resolveHeroPressureHpa(
            adjustedPressureHpa = activeAdjustedCurrent?.surfacePressure,
            current = current,
            mountainAltitudeM = mountain.altitude,
            targetAltitudeM = activeAltitude,
            baseTempC = peakTempC,
            targetTempC = activeTemp
        )
    }

    val activeHumidity: Double? = remember(
        activeAdjustedCurrent,
        current,
        mountain.altitude,
        activeAltitude,
        peakTempC,
        activeTemp,
        activePressure
    ) {
        resolveHeroHumidityPct(
            adjustedHumidityPct = activeAdjustedCurrent?.relativeHumidity2m,
            current = current,
            mountainAltitudeM = mountain.altitude,
            targetAltitudeM = activeAltitude,
            baseTempC = peakTempC,
            targetTempC = activeTemp,
            targetPressureHpa = activePressure
        )
    }

    // 6. RealFeel Composite (Wind Chill for cold, Heat Index for hot, Dry Bulb otherwise)
    val activeApparent: Double? = remember(
        activeAdjustedCurrent,
        activeTemp,
        activeWind,
        activeHumidity,
        tempUnit
    ) {
        activeAdjustedCurrent?.apparentTemperature?.let {
            MountaineeringHelper.normalizeTemperatureOrNull(it, tempUnit)
        } ?: MountaineeringHelper.calculateApparentTemperatureOrNull(
            temp = activeTemp,
            windSpeed = activeWind,
            humidityPct = activeHumidity,
            isNight = false
        )
    }

    val activeOxygenPct: Double? = remember(activePressure) {
        activePressure?.let { (it / 1013.25) * 100.0 }
    }

    // 5. Dynamic always-visible safety status (never collapses when altitude changes).
    val heroAlert = remember(
        activeWind,
        activeGusts,
        activeApparent,
        activeTemp,
        activeOxygenPct,
        precipitationOutlook,
        current?.weatherCode,
        activeAltitude
    ) {
        evaluateHeroConditions(
            windSpeed = activeWind,
            windGusts = activeGusts,
            apparentTemp = activeApparent,
            airTemp = activeTemp,
            oxygenPct = activeOxygenPct,
            precipitationProbability = precipitationOutlook.probability.takeIf {
                precipitationOutlook.probabilityAvailable
            },
            weatherCode = current?.let {
                WeatherCodeHelper.normalizeWeatherCode(it.weatherCode)
            } ?: WeatherCodeHelper.UNKNOWN_CODE,
            altitudeM = activeAltitude
        )
    }
    val heroAlertLevel = heroAlert.level

    // Generate altitudes in descending order: start from peak/summit altitude down to 1000m
    val altitudeSteps = remember(mountain.altitude) {
        val steps = mutableListOf<Int>()
        var currentStep = 1000
        while (currentStep < mountain.altitude) {
            steps.add(currentStep)
            currentStep += 500
        }
        if (mountain.altitude > 1000) {
            if (steps.isEmpty() || steps.last() != mountain.altitude) {
                steps.add(mountain.altitude)
            }
        } else {
            steps.add(mountain.altitude)
        }
        steps.reversed()
    }

    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("mountain_hero_card"),
        shape = RoundedCornerShape(28.dp),
        border = BorderStroke(
            width = 1.2.dp,
            brush = Brush.horizontalGradient(
                colors = listOf(
                    getAccentColor().copy(alpha = 0.50f),
                    Color(0xFF4A00E0).copy(alpha = 0.15f),
                    getAccentColor().copy(alpha = 0.50f)
                )
            )
        ),
        colors = CardDefaults.cardColors(
            containerColor = getCardBgColor(Color(0xFF0A0E17))
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = if (isDark) listOf(
                            Color(0xFF141924),
                            Color(0xFF090C12)
                        ) else listOf(
                            Color(0xFFF8FAFC),
                            Color(0xFFF1F5F9)
                        )
                    )
                )
                .padding(22.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Top row: Tech Badge & GPS coordinates & Heart Favorite Icon
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(RoundedCornerShape(100))
                                .background(getAccentColor())
                        )
                        Text(
                            text = "دیدبان دیجیتال صعود",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = getAccentColor(),
                            letterSpacing = 0.5.sp
                        )
                    }
                    
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // 4. Nowcast vs Forecast Badge
                        val timeString = weather.current?.time?.split("T")?.getOrNull(1)?.take(5) ?: ""
                        val pTime = if (timeString.isNotEmpty()) PersianDateHelper.formatToPersianDigits(timeString) else ""
                        val nowcastBadgeColor = when (observationFreshness) {
                            HeroObservationFreshness.LIVE ->
                                if (isDark) Color(0xFF00E676) else Color(0xFF15803D)
                            HeroObservationFreshness.DELAYED ->
                                if (isDark) Color(0xFFFFB300) else Color(0xFFB45309)
                            HeroObservationFreshness.UNKNOWN ->
                                if (isDark) Color(0xFF94A3B8) else Color(0xFF475569)
                        }
                        val nowcastBadgeText = when (observationFreshness) {
                            HeroObservationFreshness.LIVE -> "مشاهدات زنده"
                            HeroObservationFreshness.DELAYED ->
                                if (pTime.isNotEmpty()) "پیش‌بینی ($pTime)" else "پیش‌بینی"
                            HeroObservationFreshness.UNKNOWN -> "زمان مشاهدات نامشخص"
                        }
                        Surface(
                            shape = RoundedCornerShape(100),
                            color = nowcastBadgeColor.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, nowcastBadgeColor.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(RoundedCornerShape(100))
                                        .background(nowcastBadgeColor)
                                )
                                Text(
                                    text = nowcastBadgeText,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = nowcastBadgeColor,
                                    maxLines = 1
                                )
                            }
                        }

                        // ساعت محلی قله (پیل مینیمال و زنده)
                        Surface(
                            shape = RoundedCornerShape(100),
                            color = getAccentColor().copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, getAccentColor().copy(alpha = 0.25f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = "Peak Local Time",
                                    tint = getAccentColor(),
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "ساعت قله: $peakLocalTimeText",
                                    fontSize = 10.sp,
                                    fontFamily = Vazirmatn,
                                    color = getTextColor(),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                    }
                }
                
                Spacer(modifier = Modifier.height(14.dp))
                
                // Prominent Mountain name and Header Action Row (Refresh + Favorite)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = mountain.persianName,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Black,
                        color = getTextColor(),
                        letterSpacing = (-0.5).sp,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Manual Refresh Button (دکمه بروزرسانی دستی)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = getAccentColor().copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, getAccentColor().copy(alpha = 0.28f)),
                            modifier = Modifier.clip(RoundedCornerShape(12.dp))
                        ) {
                            IconButton(
                                onClick = onRefreshClick,
                                enabled = !isRefreshing,
                                modifier = Modifier
                                    .testTag("refresh_button")
                                    .size(38.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "بروزرسانی دستی هواشناسی",
                                    tint = getAccentColor(),
                                    modifier = Modifier
                                        .size(20.dp)
                                        .rotate(rotationAngle)
                                )
                            }
                        }

                        // Add to Favorites Button (دکمه افزودن به علاقه‌مندی‌ها)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (mountain.isPinned) Color(0xFFFF5252).copy(alpha = 0.15f) else getTextColor(0.05f),
                            border = BorderStroke(1.dp, if (mountain.isPinned) Color(0xFFFF5252).copy(alpha = 0.40f) else getTextColor(0.12f)),
                            modifier = Modifier.clip(RoundedCornerShape(12.dp))
                        ) {
                            IconButton(
                                onClick = onPinToggle,
                                modifier = Modifier
                                    .testTag("favorite_button")
                                    .size(38.dp)
                            ) {
                                Icon(
                                    imageVector = if (mountain.isPinned) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = "افزودن به علاقه‌مندی‌ها",
                                    tint = if (mountain.isPinned) Color(0xFFFF5252) else getTextColor(0.70f),
                                    modifier = Modifier
                                        .size(20.dp)
                                        .scale(favoriteScale)
                                )
                            }
                        }
                    }
                }
                
                // Dynamic Live Weather Subtitle (Replaces duplicate weather parameters with sleek height profile indicator)
                val activeZoneLabel = remember(activeAltitude, mountain.altitude) {
                    if (activeAltitude == mountain.altitude) "قله صعود"
                    else {
                        val zRatio = activeAltitude.toDouble() / mountain.altitude
                        when {
                            zRatio <= 0.35 -> "نزدیک به کوهپایه"
                            zRatio <= 0.62 -> "دامنه اصلی صعود"
                            zRatio <= 0.85 -> "یال منتهی به خط‌الراس"
                            else -> "شانه و چندقدمی قله"
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Explore,
                        contentDescription = "Active altitude radar monitoring",
                        tint = getAccentColor(),
                        modifier = Modifier.size(14.dp)
                    )
                    
                    Text(
                        text = "جبهه صعود تحت ارزیابی: ${PersianDateHelper.formatToPersianDigits(activeAltitude)} متر (${activeZoneLabel})",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = getTextColor(0.85f),
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
                
                Spacer(modifier = Modifier.height(16.dp))
                
                // Location and Range info inside custom cyberpunk minimalist chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Province Pill
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = getTextColor(0.03f),
                            border = BorderStroke(0.6.dp, getTextColor(0.08f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.LocationOn,
                                    contentDescription = "Province",
                                    modifier = Modifier.size(12.dp),
                                    tint = getAccentColor()
                                )
                                Text(
                                    text = mountain.persianProvince,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = getTextColor(0.85f)
                                )
                            }
                        }
                        
                        // Range Pill
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = getTextColor(0.03f),
                            border = BorderStroke(0.6.dp, getTextColor(0.08f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FilterHdr,
                                    contentDescription = "Range",
                                    modifier = Modifier.size(12.dp),
                                    tint = getAccentColor()
                                )
                                Text(
                                    text = mountain.range,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = getTextColor(0.85f)
                                )
                            }
                        }
                    }

                    // Luxury Cyan Altitude Pill
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        getAccentColor().copy(alpha = 0.12f),
                                        getAccentColor().copy(alpha = 0.04f)
                                    )
                                )
                            )
                            .border(1.dp, getAccentColor().copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(RoundedCornerShape(100))
                                    .background(Color(0xFFFFD54F)) // golden summit dot
                            )
                            Text(
                                text = "${PersianDateHelper.formatToPersianDigits(mountain.altitude)} متر",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black,
                                color = getTextColor()
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Weather Snapshot Panel — calm, minimal, and scannable at a glance.
                val tempLevel = RiskAggregation.worstOf(
                    RiskPolicy.coldAirOrNull(activeTemp),
                    RiskPolicy.heatAirOrNull(activeTemp)
                )
                val tempColor = RiskPalette.tint(tempLevel, isDark)
                val panelShape = RoundedCornerShape(24.dp)
                val alertTone = RiskPalette.tone(heroAlert.riskLevel, isDark)
                val alertColor = alertTone.tint
                val alertIcon = when (heroAlertLevel) {
                    HeroAlertLevel.DANGER -> Icons.Default.Warning
                    HeroAlertLevel.CAUTION -> Icons.Default.Info
                    HeroAlertLevel.SAFE -> Icons.Default.CheckCircle
                    null -> Icons.Default.Info
                }
                val panelBorderColor = alertTone.border
                val panelBackground = Brush.verticalGradient(
                    colors = if (isDark) {
                        listOf(Color(0xFF111A28), Color(0xFF0A0F18))
                    } else {
                        listOf(Color(0xFFFFFFFF), Color(0xFFF6F9FC))
                    }
                )

                // Dynamic status copy — the banner itself never leaves the layout.
                val pAppAlertFormatted = activeApparent?.let {
                    PersianDateHelper.formatToPersianDigits(
                        String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(it))
                    )
                } ?: "—"
                val appAlertSign = if (activeApparent != null && activeApparent < -0.05) "−" else ""
                val pWindAlert = activeWind?.let {
                    PersianDateHelper.formatToPersianDigits(
                        String.format(java.util.Locale.US, "%.0f", it)
                    )
                } ?: "—"
                val pGustAlert = activeGusts?.let {
                    PersianDateHelper.formatToPersianDigits(
                        String.format(java.util.Locale.US, "%.0f", it)
                    )
                } ?: "—"
                val pOxyAlert = activeOxygenPct?.let {
                    PersianDateHelper.formatToPersianDigits(it.toInt())
                } ?: "—"
                val pPrecipAlert = if (precipitationOutlook.probabilityAvailable) {
                    PersianDateHelper.formatToPersianDigits(precipitationOutlook.probability)
                } else {
                    "—"
                }
                val pAltAlert = PersianDateHelper.formatToPersianDigits(activeAltitude)
                val pAirAlertFormatted = activeTemp?.let {
                    PersianDateHelper.formatToPersianDigits(
                        String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(it))
                    )
                } ?: "—"
                val airAlertSign = if (activeTemp != null && activeTemp < -0.05) "−" else ""
                val genericAlertSummary =
                    "ارتفاع $pAltAlert متر  •  باد $pWindAlert ک‌م/س  •  دمای حسی \u200E$appAlertSign$pAppAlertFormatted°C"

                // All cause flags come from the central risk evaluation so the copy below can
                // never drift from the actual hero alert level.
                val hasWindDanger = heroAlert.wind == RiskLevel.DANGER
                val hasGustDanger = heroAlert.gusts == RiskLevel.DANGER
                val hasColdDanger = heroAlert.cold == RiskLevel.DANGER
                val hasHeatDanger = heroAlert.heat == RiskLevel.DANGER
                val hasOxygenDanger = heroAlert.oxygen == RiskLevel.DANGER
                val hasPrecipDanger = heroAlert.precipitation == RiskLevel.DANGER
                val hasThunderDanger = heroAlert.thunder == RiskLevel.DANGER
                val dangerCauseCount = listOf(
                    hasWindDanger, hasGustDanger, hasColdDanger, hasHeatDanger,
                    hasOxygenDanger, hasPrecipDanger, hasThunderDanger
                ).count { it }

                val hasWindCaution = heroAlert.windLevel == RiskLevel.CAUTION
                val hasThermalCaution = heroAlert.thermalLevel == RiskLevel.CAUTION
                val hasOxygenCaution = heroAlert.oxygen == RiskLevel.CAUTION
                val hasPrecipCaution = heroAlert.precipitation == RiskLevel.CAUTION
                val cautionCauseCount = listOf(
                    hasWindCaution, hasThermalCaution, hasOxygenCaution, hasPrecipCaution
                ).count { it }

                val heroAlertTitle = when (heroAlertLevel) {
                    HeroAlertLevel.DANGER -> when {
                        dangerCauseCount > 1 -> "هشدار شرایط پرخطر"
                        hasWindDanger || hasGustDanger -> "هشدار باد شدید"
                        hasColdDanger -> "هشدار سرمای شدید"
                        hasHeatDanger -> "هشدار گرمای شدید"
                        hasOxygenDanger -> "هشدار کمبود اکسیژن"
                        hasThunderDanger -> "هشدار رعدوبرق"
                        else -> "هشدار بارش شدید"
                    }
                    HeroAlertLevel.CAUTION -> when {
                        cautionCauseCount > 1 -> "شرایط نیازمند احتیاط"
                        hasWindCaution -> "احتیاط در برابر باد"
                        hasThermalCaution -> "احتیاط در برابر دما"
                        hasOxygenCaution -> "احتیاط: کاهش اکسیژن"
                        else -> "احتیاط: احتمال بارش"
                    }
                    HeroAlertLevel.SAFE -> "شرایط جوی مساعد"
                    null -> "وضعیت جوی نامشخص"
                }

                val hasColdApparentDanger = RiskPolicy.coldApparentOrNull(activeApparent) == RiskLevel.DANGER
                val hasHeatApparentDanger = RiskPolicy.heatApparentOrNull(activeApparent) == RiskLevel.DANGER
                val hasColdApparentCaution = RiskPolicy.coldApparentOrNull(activeApparent) == RiskLevel.CAUTION
                val hasHeatApparentCaution = RiskPolicy.heatApparentOrNull(activeApparent) == RiskLevel.CAUTION

                val dangerRiskParts = buildList {
                    if (hasColdDanger) {
                        if (hasColdApparentDanger) add("دمای حسی \u200E$appAlertSign$pAppAlertFormatted°C")
                        else add("دمای هوا \u200E$airAlertSign$pAirAlertFormatted°C")
                    }
                    if (hasHeatDanger) {
                        if (hasHeatApparentDanger) add("دمای محسوس \u200E$appAlertSign$pAppAlertFormatted°C")
                        else add("دمای هوا \u200E$airAlertSign$pAirAlertFormatted°C")
                    }
                    if (hasWindDanger) add("باد $pWindAlert ک‌م/س")
                    if (hasGustDanger) add("تندباد $pGustAlert ک‌م/س")
                    if (hasOxygenDanger) add("اکسیژن $pOxyAlert٪")
                    if (hasThunderDanger) add("رعدوبرق")
                    if (hasPrecipDanger) add("احتمال بارش $pPrecipAlert٪")
                }
                val cautionRiskParts = buildList {
                    if (hasWindCaution) {
                        if (heroAlert.wind == RiskLevel.CAUTION) add("باد $pWindAlert ک‌م/س")
                        else add("تندباد $pGustAlert ک‌م/س")
                    }
                    if (hasThermalCaution) {
                        if (heroAlert.heat == RiskLevel.CAUTION && heroAlert.cold == RiskLevel.SAFE) {
                            if (hasHeatApparentCaution) add("دمای محسوس \u200E$appAlertSign$pAppAlertFormatted°C")
                            else add("دمای هوا \u200E$airAlertSign$pAirAlertFormatted°C")
                        } else {
                            if (hasColdApparentCaution) add("دمای حسی \u200E$appAlertSign$pAppAlertFormatted°C")
                            else add("دمای هوا \u200E$airAlertSign$pAirAlertFormatted°C")
                        }
                    }
                    if (hasOxygenCaution) add("اکسیژن $pOxyAlert٪")
                    if (hasPrecipCaution) add("احتمال بارش $pPrecipAlert٪")
                }
                val heroAlertDetail = when (heroAlertLevel) {
                    HeroAlertLevel.SAFE -> genericAlertSummary
                    HeroAlertLevel.CAUTION, HeroAlertLevel.DANGER -> {
                        val parts = if (heroAlertLevel == HeroAlertLevel.DANGER) dangerRiskParts else cautionRiskParts
                        if (parts.isEmpty()) {
                            genericAlertSummary
                        } else {
                            "ارتفاع $pAltAlert متر  •  ${parts.take(2).joinToString("  •  ")}"
                        }
                    }
                    null -> "داده‌های حیاتی ناقص است؛ ارزیابی ایمنی ممکن نیست"
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(panelShape)
                        .background(panelBackground)
                        .border(1.dp, panelBorderColor, panelShape)
                        .padding(18.dp)
                ) {
                    // Persistent dynamic status banner — same structure and height at every altitude,
                    // so switching altitude steps never causes a layout jump.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(alertTone.container)
                            .border(
                                1.dp,
                                alertTone.border,
                                RoundedCornerShape(14.dp)
                            )
                            .padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Icon(
                            imageVector = alertIcon,
                            contentDescription = heroAlertTitle,
                            tint = alertColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = heroAlertTitle,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Black,
                                color = alertColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = heroAlertDetail,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = alertColor.copy(alpha = 0.88f),
                                lineHeight = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))

                    // Primary readout: actual air temperature + condition glyph.
                    val weatherCode = WeatherCodeHelper.normalizeWeatherCode(current?.weatherCode)
                    val weatherIsDay = current?.isDay?.takeIf { it == 0 || it == 1 } ?: 1
                    val conditionTint = remember(weatherCode, weatherIsDay, isDark) {
                        WeatherCodeHelper.getConditionAccentColor(weatherCode, weatherIsDay, isDark)
                    }
                    val dominantConditionText = remember(weatherCode, weatherIsDay) {
                        WeatherCodeHelper.getDescription(weatherCode, weatherIsDay)
                    }

                    val mainDisplayTemp = activeTemp
                    val pMainTempFormatted = mainDisplayTemp?.let {
                        PersianDateHelper.formatToPersianDigits(
                            String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(it))
                        )
                    } ?: "—"
                    val mainSign = if (mainDisplayTemp != null && mainDisplayTemp < -0.05) "−" else ""
                    val apparentNow = activeApparent
                    val tempNow = activeTemp
                    val feelsDiff = if (apparentNow != null && tempNow != null) {
                        apparentNow - tempNow
                    } else {
                        null
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "دمای واقعی هوا",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = getTextColor(0.52f),
                                letterSpacing = 0.2.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            CompositionLocalProvider(
                                LocalLayoutDirection provides LayoutDirection.Ltr
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = "\u200E$mainSign$pMainTempFormatted",
                                        fontSize = 38.sp,
                                        fontWeight = FontWeight.Black,
                                        color = tempColor
                                    )
                                    if (mainDisplayTemp != null) {
                                        Text(
                                            text = "°C",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Black,
                                            color = tempColor.copy(alpha = 0.85f),
                                            modifier = Modifier.padding(bottom = 7.dp),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))

                            // Feels-like (wind chill / heat) stays visually attached to the actual temperature.
                            if (apparentNow != null && tempNow != null &&
                                kotlin.math.abs(apparentNow - tempNow) >= 0.5
                            ) {
                                val isColder = apparentNow - tempNow < 0.0
                                val feelLevel = RiskAggregation.worstOf(
                                    RiskPolicy.coldApparentOrNull(apparentNow),
                                    RiskPolicy.heatApparentOrNull(apparentNow)
                                )
                                val feelColor = RiskPalette.tint(feelLevel, isDark)
                                val pFeelFormatted = PersianDateHelper.formatToPersianDigits(
                                    String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(apparentNow))
                                )
                                val feelSign = if (apparentNow < -0.05) "−" else ""
                                val feelLabel = if (isColder) "سوزباد" else "دمای محسوس"
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isColder) WeatherMetricIcons.WindChill else WeatherMetricIcons.Temperature,
                                        contentDescription = null,
                                        tint = feelColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "$feelLabel:",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = getTextColor(0.58f)
                                    )
                                    Text(
                                        text = "\u200E$feelSign$pFeelFormatted°C",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Black,
                                        color = feelColor
                                    )
                                }
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = WeatherMetricIcons.Temperature,
                                        contentDescription = null,
                                        tint = getTextColor(0.45f),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (feelsDiff == null) {
                                            "دمای محسوس نامشخص"
                                        } else {
                                            "بدون تفاوت محسوس با دمای هوا"
                                        },
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = getTextColor(0.5f)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(conditionTint.copy(alpha = if (isDark) 0.10f else 0.08f))
                                .border(
                                    1.dp,
                                    conditionTint.copy(alpha = if (isDark) 0.24f else 0.20f),
                                    RoundedCornerShape(20.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = WeatherCodeHelper.getIcon(weatherCode, weatherIsDay),
                                contentDescription = dominantConditionText,
                                tint = conditionTint,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Dominant weather phenomenon for the selected altitude: plain-language
                    // readout of the current sky condition right under the larger condition glyph.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(13.dp))
                            .background(conditionTint.copy(alpha = if (isDark) 0.07f else 0.06f))
                            .border(
                                1.dp,
                                conditionTint.copy(alpha = if (isDark) 0.20f else 0.18f),
                                RoundedCornerShape(13.dp)
                            )
                            .padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(30.dp)
                                .clip(RoundedCornerShape(100))
                                .background(conditionTint)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "پدیده جوی غالب",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = getTextColor(0.52f),
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = dominantConditionText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = getTextColor(0.92f),
                                lineHeight = 15.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // 3-hour precipitation summary for the active altitude.
                    val heroPrecipAvailable = precipitationOutlook.probabilityAvailable
                    val heroPrecipPhaseKnown = precipitationOutlook.phaseKnown
                    val heroPrecipActive = heroPrecipAvailable && precipitationOutlook.probability > 0
                    val heroPrecipIsSnow = heroPrecipPhaseKnown && precipitationOutlook.isSnow
                    val heroPrecipColor = when {
                        heroPrecipActive && heroPrecipPhaseKnown ->
                            getPrecipitationAccentColor(true, heroPrecipIsSnow)
                        heroPrecipActive -> RiskPalette.tint(null, isDark)
                        else -> getTextColor(0.45f)
                    }
                    val heroPrecipValueColor = if (heroPrecipActive) {
                        heroPrecipColor
                    } else {
                        getTextColor(0.48f)
                    }
                    val heroPrecipIcon = if (heroPrecipPhaseKnown) {
                        WeatherCodeHelper.getPrecipitationTypeIcon(
                            weatherCode = precipitationOutlook.weatherCode,
                            temperatureC = precipitationOutlook.temperatureC,
                            snowOverride = heroPrecipIsSnow
                        )
                    } else {
                        WeatherMetricIcons.Cloud
                    }
                    val heroPrecipDescription = when {
                        !heroPrecipPhaseKnown -> "وضعیت نوع بارش نامشخص"
                        heroPrecipIsSnow -> "احتمال بارش برف"
                        else -> "احتمال بارش باران"
                    }
                    val heroPrecipSubtitle = when {
                        !heroPrecipAvailable -> "داده در دسترس نیست"
                        precipitationOutlook.probability <= 0 -> "بارش محتمل نیست"
                        !heroPrecipPhaseKnown -> "نوع بارش نامشخص"
                        heroPrecipIsSnow && precipitationOutlook.snowAmountCm != null &&
                            precipitationOutlook.snowAmountCm > 0.05 -> {
                            val snowAmt = PersianDateHelper.formatToPersianDigits(
                                String.format(java.util.Locale.US, "%.1f", precipitationOutlook.snowAmountCm)
                            )
                            "برف تازه: $snowAmt س‌م"
                        }
                        heroPrecipIsSnow -> "بارش برف"
                        else -> "بارش باران"
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(15.dp))
                            .background(
                                if (heroPrecipActive) {
                                    heroPrecipColor.copy(alpha = if (isDark) 0.10f else 0.07f)
                                } else {
                                    getTextColor(if (isDark) 0.035f else 0.025f)
                                }
                            )
                            .border(
                                1.dp,
                                if (heroPrecipActive) {
                                    heroPrecipColor.copy(alpha = 0.24f)
                                } else {
                                    getTextColor(0.07f)
                                },
                                RoundedCornerShape(15.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(heroPrecipColor.copy(alpha = if (heroPrecipActive) 0.14f else 0.07f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = heroPrecipIcon,
                                contentDescription = heroPrecipDescription,
                                tint = heroPrecipColor,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "احتمال بارش ۳ ساعته",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = getTextColor(0.58f),
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = heroPrecipSubtitle,
                                fontSize = 9.5.sp,
                                fontWeight = if (heroPrecipActive) FontWeight.Bold else FontWeight.Medium,
                                color = if (heroPrecipActive) heroPrecipColor else getTextColor(0.5f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = if (heroPrecipAvailable) {
                                "${PersianDateHelper.formatToPersianDigits(precipitationOutlook.probability)}٪"
                            } else {
                                "—"
                            },
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Black,
                            color = heroPrecipValueColor,
                            maxLines = 1
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Quiet 3-column metric strip: wind / gusts / oxygen.
                    val pWind = activeWind?.let {
                        PersianDateHelper.formatToPersianDigits(
                            String.format(java.util.Locale.US, "%.0f", it)
                        )
                    } ?: "—"
                    val pGusts = activeGusts?.let {
                        PersianDateHelper.formatToPersianDigits(
                            String.format(java.util.Locale.US, "%.0f", it)
                        )
                    } ?: "—"
                    val pOxy = activeOxygenPct?.let {
                        PersianDateHelper.formatToPersianDigits(it.toInt())
                    } ?: "—"
                    val windTileColor = RiskPalette.tint(heroAlert.wind, isDark)
                    val gustTileColor = RiskPalette.tint(heroAlert.gusts, isDark)
                    val oxyTileColor = RiskPalette.tint(heroAlert.oxygen, isDark)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HeroMetricItem(
                            modifier = Modifier.weight(1f),
                            icon = WeatherMetricIcons.Wind,
                            label = "باد",
                            value = pWind,
                            unit = if (activeWind != null) "ک‌م/س" else null,
                            color = windTileColor,
                            mutedColor = getTextColor(0.54f)
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(36.dp)
                                .background(getTextColor(0.09f))
                        )
                        HeroMetricItem(
                            modifier = Modifier.weight(1f),
                            icon = WeatherMetricIcons.Gust,
                            label = "تندباد",
                            value = pGusts,
                            unit = if (activeGusts != null) "ک‌م/س" else null,
                            color = gustTileColor,
                            mutedColor = getTextColor(0.54f)
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(36.dp)
                                .background(getTextColor(0.09f))
                        )
                        HeroMetricItem(
                            modifier = Modifier.weight(1f),
                            icon = WeatherMetricIcons.Oxygen,
                            label = "اکسیژن",
                            value = if (activeOxygenPct != null) "$pOxy٪" else "—",
                            color = oxyTileColor,
                            mutedColor = getTextColor(0.54f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Cyberpunk styled thin divider line
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(RoundedCornerShape(100))
                            .background(getAccentColor())
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(1.dp)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        getAccentColor().copy(alpha = 0.3f),
                                        getTextColor(0.04f)
                                    )
                                )
                            )
                    )
                }
                
                Spacer(modifier = Modifier.height(14.dp))

                // 2. Linear Elevation Profiler Panel
                val minGaugeElevation = if (mountain.altitude > 1000) 1000 else 500
                val maxGaugeElevation = mountain.altitude.coerceAtLeast(minGaugeElevation + 1)
                val rangeGauge = (maxGaugeElevation - minGaugeElevation).coerceAtLeast(1)
                val markerRatio = ((activeAltitude - minGaugeElevation).coerceAtLeast(0) / rangeGauge.toDouble()).coerceIn(0.0, 1.0)
                val freezeColor = if (isDark) Color(0xFF00FFE0) else Color(0xFF0E7490)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (isDark) Color(0xFF111622).copy(alpha = 0.5f) else Color(0xFFF1F5F9).copy(alpha = 0.6f))
                        .border(1.dp, if (isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Explore,
                                contentDescription = null,
                                tint = getAccentColor(),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "نیم‌رخ ارتفاعی صعود:",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = getTextColor(0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(getAccentColor().copy(alpha = 0.12f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "سنجش جاری: ${PersianDateHelper.formatToPersianDigits(activeAltitude)} متر",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                color = getAccentColor(),
                                maxLines = 1
                            )
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(16.dp))
                    
                    // The Sleek Custom Track Gauge. The outer box is slightly taller
                    // than the track so the freeze-level marker can protrude like a
                    // slider notch and stay legible over the gradient in both themes.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(12.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isDark) Color(0xFF090D14) else Color(0xFFE2E8F0))
                                .border(0.5.dp, getTextColor(0.08f), RoundedCornerShape(6.dp))
                        ) {
                            // Active progress fill up to activeAltitude
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(markerRatio.toFloat())
                                    .align(Alignment.CenterStart)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.horizontalGradient(
                                                colors = listOf(
                                                    Color(0xFF4A00E0).copy(alpha = 0.6f),
                                                    getAccentColor().copy(alpha = 0.9f)
                                                )
                                            )
                                        )
                                )
                                // Thin needle marking the currently selected altitude on the climb
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .width(2.dp)
                                        .align(Alignment.CenterEnd)
                                        .background(getTextColor(0.9f))
                                )
                            }

                            // Gradient overlay for the freeze zone (from freezingLevelHeight upwards)
                            freezingLevelHeight?.takeIf { it < maxGaugeElevation }?.let { freezeHeight ->
                                val freezeStartRatio = ((freezeHeight - minGaugeElevation).coerceAtLeast(0.0) / rangeGauge.toDouble()).coerceIn(0.0, 1.0)
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(1f - freezeStartRatio.toFloat())
                                        .align(Alignment.CenterEnd)
                                        .background(
                                            Brush.horizontalGradient(
                                                colors = if (isDark) listOf(
                                                    Color(0xFF00E5FF).copy(alpha = 0.25f),
                                                    Color(0xFF02AABD).copy(alpha = 0.05f)
                                                ) else listOf(
                                                    Color(0xFF38BDF8).copy(alpha = 0.45f),
                                                    Color(0xFF0EA5E9).copy(alpha = 0.14f)
                                                )
                                            )
                                        )
                                )
                            }
                        }

                        // Freezing level marker: high-contrast notch over the track
                        freezingLevelHeight?.takeIf {
                            it in (minGaugeElevation.toDouble()..maxGaugeElevation.toDouble())
                        }?.let { freezeHeight ->
                            val freezeRatio = ((freezeHeight - minGaugeElevation) / rangeGauge.toDouble()).coerceIn(0.0, 1.0)
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(freezeRatio.toFloat())
                                    .align(Alignment.CenterStart)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        // Center the 6dp pill exactly on the threshold line.
                                        .absoluteOffset(x = (-3).dp)
                                        .width(6.dp)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(if (isDark) Color(0xFF0A0F18) else Color.White)
                                        .border(1.dp, freezeColor, RoundedCornerShape(3.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(2.dp)
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(1.dp))
                                            .background(freezeColor)
                                    )
                                }
                            }
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(10.dp))
                    
                    // Space-paired legend beneath the track bar to prevent overlap
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "کوهپایه (${PersianDateHelper.formatToPersianDigits(minGaugeElevation)} متر)",
                            fontSize = 9.5.sp,
                            color = getTextColor(0.55f),
                            fontWeight = FontWeight.Bold
                        )
                        
                        Text(
                            text = "🏔️ قله (${PersianDateHelper.formatToPersianDigits(maxGaugeElevation)} متر)",
                            fontSize = 9.5.sp,
                            color = getTextColor(0.85f),
                            fontWeight = FontWeight.Black
                        )
                    }
                    
                    Spacer(modifier = Modifier.height(12.dp))
                    
                    // Freezing level summary — tinted by route freeze state so the
                    // mountaineer can read the risk at a glance without decoding an emoji.
                    val freezeTitle: String
                    val freezeDescription: String
                    val freezeTint: Color
                    if (freezingLevelHeight == null) {
                        freezeTitle = "تراز انجماد نامشخص"
                        freezeDescription = "داده دمای معتبر در دسترس نیست؛ وضعیت یخبندان مسیر را میدانی بررسی کنید."
                        freezeTint = RiskPalette.tint(null, isDark)
                    } else {
                        val freezeLevel = freezingLevelHeight
                        val freezeLevelText = PersianDateHelper.formatToPersianDigits(freezeLevel.toInt())
                        when {
                            freezeLevel > maxGaugeElevation.toDouble() -> {
                                freezeTitle = "تراز انجماد: $freezeLevelText متر (بالاتر از قله)"
                                freezeDescription = "کل مسیر صعود عاری از یخبندان سطحی است."
                                freezeTint = RiskPalette.tint(RiskLevel.SAFE, isDark)
                            }
                            freezeLevel <= minGaugeElevation.toDouble() -> {
                                freezeTitle = "تراز انجماد: $freezeLevelText متر (زیر کوهپایه)"
                                freezeDescription = "یخبندان از کوهپایه تا قله؛ پوشش زمستانی و یخ‌شکن همراه داشته باشید."
                                freezeTint = freezeColor
                            }
                            else -> {
                                freezeTitle = "تراز انجماد: $freezeLevelText متر"
                                freezeDescription = "از این ارتفاع به بالا احتمال یخبندان و برف منجمد؛ یخ‌شکن و پوشش زمستانی همراه داشته باشید."
                                freezeTint = freezeColor
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(freezeTint.copy(alpha = if (isDark) 0.08f else 0.06f))
                            .border(
                                0.5.dp,
                                freezeTint.copy(alpha = if (isDark) 0.20f else 0.18f),
                                RoundedCornerShape(12.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(freezeTint.copy(alpha = if (isDark) 0.14f else 0.10f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = WeatherMetricIcons.Frost,
                                contentDescription = null,
                                tint = freezeTint,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = freezeTitle,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                color = freezeTint,
                                lineHeight = 14.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = freezeDescription,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = getTextColor(0.58f),
                                lineHeight = 14.5.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // 3. Interactive Altitude climbing detailed radar list
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = WeatherMetricIcons.Wind,
                        contentDescription = "رادار باد",
                        tint = getAccentColor(),
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "رادار پله‌های ارتفاعی:",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Black,
                        color = getTextColor(),
                        maxLines = 1
                    )
                }
                
                Spacer(modifier = Modifier.height(10.dp))

                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("altitude_chips_row"),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(altitudeSteps, key = { it }) { step ->
                        val isSelected = step == activeAltitude
                        val isSummit = step == mountain.altitude

                        // ── Per-step physical metrics ─────────────────────────────
                        // Every one of these is a (somewhat) expensive physics call
                        // (barometric pressure, wind power-law, humidity scaling,
                        // apparent temperature) and is a PURE function of
                        // (step, weather.current, mountain, peak*). Memoize each in
                        // remember() so scrolling / the per-minute clock / parent
                        // recompositions do NOT force a full recompute for every
                        // visible altitude chip. Behaviour is identical to the
                        // original per-composition computation — only the
                        // re-computation cost moves off the scroll path.
                        // Single shared altitude-adjusted snapshot drives every chip metric
                        // and the per-step safety report, so displayed values can never drift
                        // from the thresholds that color the chip.
                        val stepCurrent = remember(
                            weather.current,
                            weather.hourly,
                            weather.utcOffsetSeconds,
                            weather.hourlyUnits,
                            step,
                            mountain.altitude,
                            mountain.name,
                            mountain.latitude,
                            mountain.longitude
                        ) {
                            weather.current?.let { cur ->
                                MountaineeringHelper.createAdjustedCurrentWeatherForAltitude(
                                    cur = cur,
                                    hourly = weather.hourly,
                                    mountainAltitude = mountain.altitude,
                                    targetAltitude = step,
                                    mountainName = mountain.name,
                                    lat = mountain.latitude,
                                    lon = mountain.longitude,
                                    apiUtcOffsetSeconds = weather.utcOffsetSeconds,
                                    units = weather.hourlyUnits
                                )
                            }
                        }

                        // Calculate temperature at this step
                        val tempAtStep: Double? = remember(
                            stepCurrent,
                            step,
                            peakTempC,
                            mountain.altitude,
                            tempUnit
                        ) {
                            stepCurrent?.let {
                                MountaineeringHelper.normalizeTemperatureOrNull(it.temperature2m, tempUnit)
                            } ?: peakTempC?.let { peakTemp ->
                                val temp = peakTemp + ((mountain.altitude - step) * 0.0065)
                                temp.takeIf { it.isFinite() }
                            }
                        }

                        val estWindAtStep: Double? = remember(
                            stepCurrent,
                            step,
                            peakWind80m,
                            baseWind10m,
                            mountain.altitude,
                            windUnit,
                            wind80Unit
                        ) {
                            val adjusted80 = MountaineeringHelper.normalizeWindSpeedOrNull(
                                stepCurrent?.windSpeed80m,
                                wind80Unit
                            )
                            val adjusted10 = MountaineeringHelper.normalizeWindSpeedOrNull(
                                stepCurrent?.windSpeed10m,
                                windUnit
                            )
                            when {
                                adjusted80 != null -> adjusted80
                                adjusted10 != null ->
                                    MountaineeringHelper.adjustWindWithAltitude(adjusted10, 10.0, 80.0)
                                peakWind80m != null -> {
                                    val calculated = MountaineeringHelper.adjustWindWithAltitude(
                                        referenceWind = peakWind80m,
                                        referenceElevation = mountain.altitude.toDouble(),
                                        targetAltitude = step.toDouble(),
                                        alpha = null
                                    )
                                    baseWind10m?.let { maxOf(calculated, it) } ?: calculated
                                }
                                else -> null
                            }
                        }

                        val estPressureAtStep: Double? = remember(
                            stepCurrent,
                            step,
                            tempAtStep,
                            weather.current,
                            mountain.altitude,
                            peakTempC
                        ) {
                            resolveHeroPressureHpa(
                                adjustedPressureHpa = stepCurrent?.surfacePressure,
                                current = weather.current,
                                mountainAltitudeM = mountain.altitude,
                                targetAltitudeM = step,
                                baseTempC = peakTempC,
                                targetTempC = tempAtStep
                            )
                        }

                        val estHumidityAtStep: Double? = remember(
                            stepCurrent,
                            step,
                            tempAtStep,
                            estPressureAtStep,
                            weather.current,
                            peakTempC,
                            mountain.altitude
                        ) {
                            resolveHeroHumidityPct(
                                adjustedHumidityPct = stepCurrent?.relativeHumidity2m,
                                current = weather.current,
                                mountainAltitudeM = mountain.altitude,
                                targetAltitudeM = step,
                                baseTempC = peakTempC,
                                targetTempC = tempAtStep,
                                targetPressureHpa = estPressureAtStep
                            )
                        }

                        // Apparent temperature (Windchill / Heat Index adjusted)
                        val estApparentAtStep: Double? = remember(
                            stepCurrent,
                            tempAtStep,
                            estWindAtStep,
                            estHumidityAtStep,
                            tempUnit
                        ) {
                            stepCurrent?.apparentTemperature?.let {
                                MountaineeringHelper.normalizeTemperatureOrNull(it, tempUnit)
                            } ?: MountaineeringHelper.calculateApparentTemperatureOrNull(
                                temp = tempAtStep,
                                windSpeed = estWindAtStep,
                                humidityPct = estHumidityAtStep,
                                isNight = false
                            )
                        }

                        // Subzero frozen status
                        val isStepFrozen = remember(tempAtStep, step, freezingLevelHeight) {
                            (tempAtStep != null && tempAtStep <= 0.0) ||
                                (freezingLevelHeight != null && step >= freezingLevelHeight)
                        }

                        // 3-hour precipitation outlook for this altitude step, using the
                        // same altitude-adjusted snow/rain phase logic as the other cards.
                        val stepPrecip = remember(
                            stepCurrent,
                            weather.hourly,
                            weather.utcOffsetSeconds,
                            step,
                            mountain.altitude,
                            mountain.name,
                            mountain.latitude,
                            mountain.longitude,
                            tempAtStep,
                            snowUnit
                        ) {
                            if (stepCurrent == null) {
                                null
                            } else {
                                val offsetHours = com.example.ui.util.AstronomicalCalculator.resolvePeakOffset(
                                    apiUtcOffsetSeconds = weather.utcOffsetSeconds,
                                    name = mountain.name,
                                    latitude = mountain.latitude,
                                    longitude = mountain.longitude
                                )
                                val currentHourIdx = MountaineeringHelper.findHourlyIndexForCurrent(
                                    current = stepCurrent,
                                    hourly = weather.hourly,
                                    offsetHours = offsetHours
                                )
                                resolvePrecipitationOutlook(
                                    hourly = weather.hourly,
                                    index = currentHourIdx,
                                    fallbackWeatherCode = WeatherCodeHelper.normalizeWeatherCode(stepCurrent.weatherCode),
                                    fallbackTemperatureC = tempAtStep,
                                    fallbackSnowfallCm = stepCurrent.snowfall,
                                    temperatureOffsetC = (mountain.altitude - step) * 0.0065,
                                    hours = 3,
                                    currentHourWeatherCode = stepCurrent.weatherCode,
                                    currentHourTemperatureC = tempAtStep,
                                    snowfallUnit = snowUnit
                                )
                            }
                        }

                        // Dynamic local safety assessment of this altitude step
                        val stepSafety = remember(
                            stepCurrent,
                            weather.hourly,
                            weather.daily,
                            step,
                            mountain,
                            weather.minutely15,
                            weather.utcOffsetSeconds,
                            tempAtStep,
                            estWindAtStep,
                            estApparentAtStep,
                            estPressureAtStep,
                            stepPrecip
                        ) {
                            if (stepCurrent != null &&
                                tempAtStep != null &&
                                estWindAtStep != null &&
                                estApparentAtStep != null &&
                                estPressureAtStep != null &&
                                stepPrecip?.probabilityAvailable == true &&
                                WeatherCodeHelper.normalizeWeatherCode(stepCurrent.weatherCode) in 0..99
                            ) {
                                // زنجیرهی آفست استاندارد — قلل DSTدار هم ۱ ساعت خطا نمیگیرند
                                val offsetHours = com.example.ui.util.AstronomicalCalculator.resolvePeakOffset(
                                    apiUtcOffsetSeconds = weather.utcOffsetSeconds,
                                    name = mountain.name,
                                    latitude = mountain.latitude,
                                    longitude = mountain.longitude
                                )
                                MountaineeringHelper.evaluateSafety(
                                    current = stepCurrent,
                                    hourly = weather.hourly,
                                    daily = weather.daily,
                                    altitudeOverride = step,
                                    slopeAngle = mountain.slopeAngle,
                                    aspect = mountain.aspect,
                                    offsetHours = offsetHours,
                                    minutely15 = weather.minutely15,
                                    summitElevation = mountain.altitude.toDouble(),
                                    baseElevation = (mountain.altitude - 1500.0).coerceAtLeast(1000.0),
                                    units = weather.hourlyUnits,
                                    latitude = mountain.latitude,
                                    longitude = mountain.longitude
                                )
                            } else {
                                null
                            }
                        }

                        val stepSafetyTone = RiskPalette.tone(
                            stepSafety?.status?.let { RiskAggregation.of(it) },
                            isDark
                        )
                        val stepSafetyColor = stepSafetyTone.tint

                        val isStepLocked = !isPremium && !isSummit
                        val premiumGoldColor = if (isDark) Color(0xFFFFD700) else Color(0xFF9A6A00)

                        val frozenColor = if (isDark) Color(0xFF00E5FF) else Color(0xFF006064)

                        val zoneLabel = when {
                            isSummit -> "قله"
                            else -> {
                                val zRatio = step.toDouble() / mountain.altitude
                                when {
                                    zRatio <= 0.35 -> "کوهپایه"
                                    zRatio <= 0.62 -> "دامنه صعود"
                                    zRatio <= 0.85 -> "یال صعود"
                                    else -> "شانه قله"
                                }
                            }
                        }

                        val stepCardBorder = if (isSelected) {
                            BorderStroke(1.8.dp, stepSafetyTone.tint)
                        } else {
                            BorderStroke(1.dp, stepSafetyTone.border)
                        }

                        val stepCardBg = if (isSelected) {
                            if (isDark) Color(0xFF1A2333) else Color(0xFFF1F6FC)
                        } else {
                            if (isDark) Color(0xFF121A28) else Color(0xFFF8FAFC)
                        }

                        // Oxygen density using actual barometric pressure
                        val oxygenPct: Double? = estPressureAtStep?.let { (it / 1013.25) * 100 }

                        val stepPrecipAvailable = stepPrecip?.probabilityAvailable == true
                        val stepPrecipProbability = stepPrecip?.probability ?: 0
                        val stepPrecipActive = stepPrecipAvailable && stepPrecipProbability > 0
                        val stepPrecipPhaseKnown = stepPrecip?.phaseKnown == true
                        val stepPrecipIsSnow = stepPrecipPhaseKnown && stepPrecip?.isSnow == true
                        val stepPrecipColor = when {
                            !stepPrecipActive -> getTextColor(0.55f)
                            !stepPrecipPhaseKnown -> RiskPalette.tint(null, isDark)
                            else -> getPrecipitationAccentColor(active = true, isSnow = stepPrecipIsSnow)
                        }
                        val stepPrecipIcon = if (stepPrecipPhaseKnown) {
                            WeatherCodeHelper.getPrecipitationTypeIcon(
                                weatherCode = stepPrecip?.weatherCode,
                                temperatureC = stepPrecip?.temperatureC,
                                snowOverride = stepPrecipIsSnow
                            )
                        } else {
                            WeatherMetricIcons.Cloud
                        }
                        val stepPrecipText = if (stepPrecipAvailable) {
                            "٪${PersianDateHelper.formatToPersianDigits(stepPrecipProbability)}"
                        } else {
                            "—"
                        }

                        val formattedWindStep = estWindAtStep?.let {
                            PersianDateHelper.formatToPersianDigits(
                                String.format(java.util.Locale.US, "%.0f", it)
                            )
                        } ?: "—"
                        val windColor = RiskPalette.tint(
                            RiskPolicy.windSpeedOrNull(estWindAtStep, step),
                            isDark
                        )
                        val oxyColor = RiskPalette.tint(
                            RiskPolicy.oxygenOrNull(oxygenPct),
                            isDark
                        )
                        val oxygenText = oxygenPct?.let {
                            "${PersianDateHelper.formatToPersianDigits(it.toInt())}٪"
                        } ?: "—"

                        Card(
                            onClick = {
                                if (isStepLocked) {
                                    onBillingTrigger()
                                } else {
                                    onAltitudeSelected(step)
                                }
                            },
                            modifier = Modifier.width(146.dp),
                            shape = RoundedCornerShape(16.dp),
                            border = stepCardBorder,
                            colors = CardDefaults.cardColors(containerColor = stepCardBg)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 11.dp, horizontal = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                // Header: zone label + lock / selected marker
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (isSummit) Icons.Default.FilterHdr else Icons.AutoMirrored.Filled.DirectionsRun,
                                        contentDescription = if (isSummit) "قله" else "پله صعود",
                                        tint = stepSafetyColor,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = zoneLabel,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = stepSafetyColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isStepLocked) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = "قفل شده",
                                            tint = premiumGoldColor,
                                            modifier = Modifier.size(10.dp)
                                        )
                                    } else if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "تراز انتخاب‌شده",
                                            tint = stepSafetyColor,
                                            modifier = Modifier.size(11.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(5.dp))

                                // Elevation: primary identifier
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = PersianDateHelper.formatToPersianDigits(step),
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Black,
                                        color = getTextColor(),
                                        maxLines = 1
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = "متر",
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = getTextColor(0.55f),
                                        maxLines = 1
                                    )
                                }

                                Spacer(modifier = Modifier.height(3.dp))

                                // Temperature with frost marker
                                val formattedTemp = tempAtStep?.let { tempValue ->
                                    val absTempStep = kotlin.math.abs(tempValue)
                                    val formattedAbsTempStep = PersianDateHelper.formatToPersianDigits(
                                        String.format(java.util.Locale.US, "%.1f", absTempStep)
                                    )
                                    val tempStepSign = if (tempValue < -0.05) "−" else if (tempValue > 0.05) "+" else ""
                                    "\u200E$tempStepSign$formattedAbsTempStep°C"
                                } ?: "—"
                                val stepTempLevel = RiskAggregation.worstOf(
                                    RiskPolicy.coldAirOrNull(tempAtStep),
                                    RiskPolicy.heatAirOrNull(tempAtStep)
                                )
                                val stepTempColor = RiskPalette.tint(stepTempLevel, isDark)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = formattedTemp,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Black,
                                        color = stepTempColor,
                                        maxLines = 1
                                    )
                                    if (isStepFrozen) {
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Icon(
                                            imageVector = WeatherMetricIcons.Frost,
                                            contentDescription = "زیر صفر",
                                            tint = frozenColor,
                                            modifier = Modifier.size(11.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(1.dp))

                                // Feels-like temperature (icon + value)
                                val formattedApparent = estApparentAtStep?.let { apparentValue ->
                                    val absApparentStep = kotlin.math.abs(apparentValue)
                                    val formattedAbsApparentStep = PersianDateHelper.formatToPersianDigits(
                                        String.format(java.util.Locale.US, "%.1f", absApparentStep)
                                    )
                                    val apparentStepSign = when {
                                        apparentValue < -0.05 -> "−"
                                        apparentValue > 0.05 -> "+"
                                        else -> ""
                                    }
                                    "\u200E$apparentStepSign$formattedAbsApparentStep°"
                                } ?: "—"
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = WeatherMetricIcons.Temperature,
                                        contentDescription = "دمای احساسی",
                                        tint = getTextColor(0.55f),
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Text(
                                        text = formattedApparent,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = getTextColor(0.68f),
                                        maxLines = 1
                                    )
                                }

                                Spacer(modifier = Modifier.height(7.dp))

                                // Compact metric strip: wind / precipitation / oxygen
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (isDark) Color.White.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.03f))
                                        .border(0.6.dp, getTextColor(0.07f), RoundedCornerShape(9.dp))
                                        .padding(horizontal = 7.dp, vertical = 5.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AltitudeMetricItem(
                                        icon = WeatherMetricIcons.Wind,
                                        value = formattedWindStep,
                                        tint = windColor
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .height(11.dp)
                                            .background(getTextColor(0.10f))
                                    )
                                    AltitudeMetricItem(
                                        icon = stepPrecipIcon,
                                        value = stepPrecipText,
                                        tint = stepPrecipColor
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .height(11.dp)
                                            .background(getTextColor(0.10f))
                                    )
                                    AltitudeMetricItem(
                                        prefix = "O₂",
                                        value = oxygenText,
                                        tint = oxyColor
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))
                
                // Bottom Divider with Cyan Node
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(1.dp)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        getTextColor(0.04f),
                                        getAccentColor().copy(alpha = 0.15f)
                                    )
                                )
                            )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(RoundedCornerShape(100))
                            .background(getAccentColor())
                    )
                }
                
                Spacer(modifier = Modifier.height(14.dp))

                // Interactive Bottom Action Bar (tactile luxury controls)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Switch Peak Cyber Button
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(getCardBgColor(Color(0xFF1C2230)))
                            .border(1.dp, getAccentColor().copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                            .clickable { onChangeClick() }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SyncAlt,
                                contentDescription = "Change peak",
                                modifier = Modifier.size(14.dp),
                                tint = getAccentColor()
                            )
                            Text(
                                text = "سوییچ قله (${PersianDateHelper.formatToPersianDigits(pinnedCount)})",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = getTextColor()
                            )
                        }
                    }



                    // Heartbeat synchronization metric
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val infiniteTransition = rememberInfiniteTransition(label = "pulse")
                        val pulseAlpha by infiniteTransition.animateFloat(
                            initialValue = 0.3f,
                            targetValue = 1.0f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(durationMillis = 1200, easing = LinearEasing),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "pulseAlpha"
                        )
                        val indicatorColor = if (isOffline) {
                            if (isDark) Color(0xFFFF5252) else Color(0xFFD32F2F)
                        } else {
                            Color(0xFF00E676)
                        }
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(RoundedCornerShape(100))
                                .background(indicatorColor.copy(alpha = pulseAlpha)),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(4.dp)
                                    .clip(RoundedCornerShape(100))
                                    .background(indicatorColor)
                            )
                        }
                        Text(
                            text = if (isOffline) {
                                if (lastUpdatedTime.isNotEmpty()) "سنجش آفلاین: $lastUpdatedTime" else "سنجش هوشمند آفلاین"
                            } else {
                                if (lastUpdatedTime.isNotEmpty()) "سنجش فعال: $lastUpdatedTime" else "سنجش هوشمند آنلاین"
                            },
                            fontSize = 9.sp,
                            color = getTextColor(0.5f),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                // Open-Meteo skill §3: the response coordinates identify the center of the
                // weather grid cell actually used for the forecast and can be a few km away
                // from the requested coordinate. Show the offset so the user always knows
                // how representative this forecast is of the exact peak location.
                val gridCellLat = weather.latitude
                val gridCellLon = weather.longitude
                if (gridCellLat != null && gridCellLon != null) {
                    val gridCellElevation = weather.elevation
                    val requestedLat = mountain.latitude
                    val requestedLon = mountain.longitude
                    // در عرض‌های جغرافیایی متوسط، طول جغرافیایی روی سطح واقعی زمین
                    // حدود cos(latitude) کوچک‌تر از عرض جغرافیایی اثر می‌گذارد.
                    val lonScale = max(0.1, cos(Math.toRadians((requestedLat + gridCellLat) / 2.0)))
                    val distanceKm = sqrt(
                        ((gridCellLat - requestedLat) * 111.32) *
                            ((gridCellLat - requestedLat) * 111.32) +
                            ((gridCellLon - requestedLon) * 111.32 * lonScale) *
                            ((gridCellLon - requestedLon) * 111.32 * lonScale)
                    )
                    val distStr = if (distanceKm >= 1.0) {
                        String.format(java.util.Locale.US, "%.1f", distanceKm)
                    } else {
                        String.format(java.util.Locale.US, "%.2f", distanceKm)
                    }
                    Text(
                        text = "خانه\u200cی سلول شبیه\u200cسازی: ${String.format(java.util.Locale.US, "%.4f", gridCellLat)}, ${String.format(java.util.Locale.US, "%.4f", gridCellLon)} (فاصله: ${distStr}km" +
                            (gridCellElevation?.let { String.format(java.util.Locale.US, " · ارتفاع سلول: %.0fm", it) } ?: "") + ")",
                        fontSize = 8.sp,
                        color = getTextColor(0.4f),
                        fontWeight = FontWeight.Normal
                    )
                }
            }
        }
    }
}
}

data class UpcomingHourRisk(
    val index: Int,
    val timeString: String,
    val hourText: String,
    val status: com.example.ui.util.SafetyStatus?,
    val riskLevel: RiskLevel?,
    val risks: HourlyRiskLevels,
    val report: com.example.ui.util.SafetyReport,
    val temp: Double?,
    val windSpeed: Double?,
    val weatherCode: Int?,
    val isDay: Int? = null,
    val precipProb: Int? = null
)

data class HazardDetailItem(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val name: String,
    val metricText: String,
    val riskVal: Int
)

data class HourlySafetyAlert(
    val status: com.example.ui.util.SafetyStatus,
    val maxRiskIndex: Int,
    val timeRanges: List<String>,
    val mainHazardName: String,
    val hazardItems: List<HazardDetailItem>,
    val isMultiHazardSynergy: Boolean,
    val actionRecommendation: String,
    val primaryIcon: androidx.compose.ui.graphics.vector.ImageVector
)

/**
 * Alert blocks are either red or yellow; a block is red when the engine flagged
 * it red or when its displayed hazard index reaches the central danger band.
 */
internal fun resolveHourlyAlertLevel(
    status: com.example.ui.util.SafetyStatus,
    maxRiskIndex: Int
): RiskLevel = if (
    status == com.example.ui.util.SafetyStatus.RED ||
    RiskPolicy.hazardIndex(maxRiskIndex) == RiskLevel.DANGER
) {
    RiskLevel.DANGER
} else {
    RiskLevel.CAUTION
}

/**
 * Maps the short-term engine label to the shared risk vocabulary. Unknown or
 * empty labels stay neutral (`null`) instead of being treated as safe.
 */
internal fun resolveImmediateRiskLevel(label: String): RiskLevel? = when (label.trim()) {
    "بسیار بالا", "بالا" -> RiskLevel.DANGER
    "متوسط" -> RiskLevel.CAUTION
    "عادی" -> RiskLevel.SAFE
    else -> null
}

private fun formatAlertTimeRange(startTimeString: String, endTimeString: String, baseTimeString: String): String {
    val startParts = startTimeString.split("T")
    val endParts = endTimeString.split("T")
    val baseParts = baseTimeString.split("T")

    val startDate = startParts.getOrNull(0) ?: ""
    val startTime = startParts.getOrNull(1)?.take(5) ?: ""
    val endDate = endParts.getOrNull(0) ?: ""
    val endTime = endParts.getOrNull(1)?.take(5) ?: ""
    val baseDate = baseParts.getOrNull(0) ?: ""

    fun getDayLabel(dateStr: String): String {
        if (dateStr.isEmpty() || baseDate.isEmpty()) return ""
        return try {
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            val d1 = sdf.parse(baseDate)
            val d2 = sdf.parse(dateStr)
            if (d1 != null && d2 != null) {
                val diffMs = d2.time - d1.time
                val diffDays = (diffMs / (24 * 60 * 60 * 1000L)).toInt()
                when (diffDays) {
                    0 -> "امروز"
                    1 -> "فردا"
                    2 -> "پس‌فردا"
                    else -> {
                        val cal = java.util.Calendar.getInstance(java.util.Locale.US)
                        cal.time = d2
                        when (cal.get(java.util.Calendar.DAY_OF_WEEK)) {
                            java.util.Calendar.SATURDAY -> "شنبه"
                            java.util.Calendar.SUNDAY -> "یکشنبه"
                            java.util.Calendar.MONDAY -> "دوشنبه"
                            java.util.Calendar.TUESDAY -> "سه‌شنبه"
                            java.util.Calendar.WEDNESDAY -> "چهارشنبه"
                            java.util.Calendar.THURSDAY -> "پنج‌شنبه"
                            java.util.Calendar.FRIDAY -> "جمعه"
                            else -> dateStr
                        }
                    }
                }
            } else ""
        } catch (e: Exception) {
            ""
        }
    }

    // Calculate actual end time (+1 hour for the last hour slot)
    var calculatedEndHour = endTime
    var calculatedEndDate = endDate
    try {
        val hourVal = endTime.take(2).toIntOrNull()
        if (hourVal != null) {
            val nextHour = hourVal + 1
            if (nextHour < 24) {
                calculatedEndHour = String.format(java.util.Locale.US, "%02d:00", nextHour)
            } else {
                calculatedEndHour = "۰۰:۰۰"
                try {
                    val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                    val d = sdf.parse(endDate)
                    if (d != null) {
                        val cal = java.util.Calendar.getInstance(java.util.Locale.US)
                        cal.time = d
                        cal.add(java.util.Calendar.DAY_OF_MONTH, 1)
                        calculatedEndDate = sdf.format(cal.time)
                    }
                } catch (_: Exception) {}
            }
        }
    } catch (_: Exception) {}

    val startDayLabel = getDayLabel(startDate)
    val endDayLabel = getDayLabel(calculatedEndDate)

    val pStartTime = PersianDateHelper.formatToPersianDigits(startTime)
    val pEndTime = if (calculatedEndHour == "۰۰:۰۰") "۰۰:۰۰" else PersianDateHelper.formatToPersianDigits(calculatedEndHour)

    return if (startDate == calculatedEndDate || (startDate != calculatedEndDate && calculatedEndHour == "۰۰:۰۰" && startDayLabel == endDayLabel)) {
        if (startDayLabel.isNotEmpty()) "$startDayLabel $pStartTime تا $pEndTime" else "$pStartTime تا $pEndTime"
    } else {
        val startPrefix = if (startDayLabel.isNotEmpty()) "$startDayLabel $pStartTime" else "$pStartTime"
        val endPrefix = if (endDayLabel.isNotEmpty()) "$endDayLabel $pEndTime" else "$pEndTime"
        "$startPrefix تا $endPrefix"
    }
}

private fun buildHourlyAlerts(
    upcomingHoursRisks: List<UpcomingHourRisk>,
    targetStatus: com.example.ui.util.SafetyStatus
): List<HourlySafetyAlert> {
    if (upcomingHoursRisks.isEmpty()) return emptyList()

    val contiguousBlocks = mutableListOf<List<UpcomingHourRisk>>()
    var currentBlock = mutableListOf<UpcomingHourRisk>()

    for (hour in upcomingHoursRisks) {
        val hourStatus = hour.status
        val hourLevel = hour.riskLevel
        if (hourStatus != null && hourLevel != null && hourStatus == targetStatus) {
            currentBlock.add(hour)
        } else {
            if (currentBlock.isNotEmpty()) {
                contiguousBlocks.add(currentBlock.toList())
                currentBlock = mutableListOf()
            }
        }
    }
    if (currentBlock.isNotEmpty()) {
        contiguousBlocks.add(currentBlock.toList())
    }

    val baseTimeString = upcomingHoursRisks.firstOrNull()?.timeString ?: ""
    // Alerts inherit the exact shared thresholds: red blocks need DANGER,
    // yellow blocks need CAUTION, including altitude-aware wind levels.
    val requiredLevel = when (targetStatus) {
        com.example.ui.util.SafetyStatus.RED -> RiskLevel.DANGER
        com.example.ui.util.SafetyStatus.YELLOW -> RiskLevel.CAUTION
        com.example.ui.util.SafetyStatus.GREEN -> RiskLevel.SAFE
    }

    data class RawAlert(
        val status: com.example.ui.util.SafetyStatus,
        val maxRiskIndex: Int,
        val timeRangeText: String,
        val mainHazardName: String,
        val hazardItems: List<HazardDetailItem>,
        val isMultiHazardSynergy: Boolean,
        val actionRecommendation: String,
        val primaryIcon: androidx.compose.ui.graphics.vector.ImageVector
    )

    val rawList = contiguousBlocks.mapNotNull { block ->
        val firstHour = block.first()
        val lastHour = block.last()
        val timeRangeText = formatAlertTimeRange(firstHour.timeString, lastHour.timeString, baseTimeString)

        val engineMaxRiskIndex = block.maxOfOrNull { it.report.riskScore } ?: 0
        val blockWorstLevel = RiskAggregation.worstOf(block.mapNotNull { it.riskLevel })
            ?: return@mapNotNull null
        // Keep the displayed index inside the band of the block's final level so
        // a central-only danger can never be shown as a low percentage.
        val maxRiskIndex = maxOf(engineMaxRiskIndex, RiskAggregation.floorScore(blockWorstLevel))
        val maxLightning = block.maxOfOrNull { it.report.lightningRisk } ?: 0
        val maxCape = block.mapNotNull { it.report.capeJKg }.maxOrNull()
        val maxWindRisk = block.maxOfOrNull { it.report.windRisk } ?: 0
        val maxWindSp = block.mapNotNull { hour ->
            hour.report.windSpeedKmH.takeIf { it.isFinite() && it >= 0.0 }
        }.maxOrNull()
        val maxWhiteout = block.maxOfOrNull { it.report.whiteoutRisk } ?: 0
        val minVis = block.mapNotNull { hour ->
            hour.report.visibilityMeters.takeIf { it.isFinite() && it >= 0.0 }
        }.minOrNull()
        val maxFrostbite = block.maxOfOrNull { it.report.frostbiteRisk } ?: 0
        val validWindChills = block.mapNotNull { hour ->
            hour.report.windChillC.takeIf { it.isFinite() && it >= -90.0 && it <= 60.0 }
        }
        val minWindChill = validWindChills.minOrNull()
        val maxAvalanche = block.maxOfOrNull { it.report.avalancheRisk } ?: 0

        val hazardItems = mutableListOf<HazardDetailItem>()
        var primaryIcon: androidx.compose.ui.graphics.vector.ImageVector? = null
        var hasThunderHazard = false
        var hasWindHazard = false
        var hasAvalancheHazard = false
        var hasVisibilityHazard = false
        var hasColdHazard = false

        // 1. Lightning / Storm — central CAPE/thunder evidence or elevated lightning index
        val hasThunderEvidence = block.any {
            it.risks.thunder?.isAtLeast(requiredLevel) == true ||
                it.risks.cape?.isAtLeast(requiredLevel) == true
        }
        if (hasThunderEvidence || maxLightning >= 40) {
            hasThunderHazard = true
            val capeText = maxCape?.let {
                val capeVal = PersianDateHelper.formatToPersianDigits(
                    String.format(java.util.Locale.US, "%.0f", it)
                )
                "ناپایداری $capeVal ژول/کیلوگرم"
            } ?: "ناپایداری نامشخص"
            hazardItems.add(
                HazardDetailItem(
                    icon = WeatherMetricIcons.Thunderstorm,
                    name = "صاعقه و رعدوبرق",
                    metricText = capeText,
                    riskVal = maxLightning
                )
            )
            if (primaryIcon == null) primaryIcon = WeatherMetricIcons.Thunderstorm
        }

        // 2. Wind — central altitude-aware wind/gust levels or index
        val isWindTriggered = block.any {
            it.risks.wind?.isAtLeast(requiredLevel) == true ||
                it.risks.gust?.isAtLeast(requiredLevel) == true
        } || RiskPolicy.hazardIndex(maxWindRisk).isAtLeast(requiredLevel)
        if (isWindTriggered) {
            hasWindHazard = true
            val windMetricText = maxWindSp?.let { speed ->
                val windSpVal = PersianDateHelper.formatToPersianDigits(
                    String.format(java.util.Locale.US, "%.0f", speed)
                )
                "سرعت $windSpVal کیلومتر/ساعت"
            } ?: "سرعت نامشخص"
            hazardItems.add(
                HazardDetailItem(
                    icon = WeatherMetricIcons.Wind,
                    name = "طوفان و باد شدید",
                    metricText = windMetricText,
                    riskVal = maxWindRisk
                )
            )
            if (primaryIcon == null) primaryIcon = WeatherMetricIcons.Wind
        }

        // 3. Avalanche — shared hazard-index bands (30 caution / 60 danger)
        val isAvTriggered = RiskPolicy.hazardIndex(maxAvalanche).isAtLeast(requiredLevel)
        if (isAvTriggered) {
            hasAvalancheHazard = true
            val lvl = PersianDateHelper.formatToPersianDigits(
                MountaineeringHelper.avalancheDangerLevel(maxAvalanche)
            )
            hazardItems.add(
                HazardDetailItem(
                    icon = androidx.compose.material.icons.Icons.Default.Landscape,
                    name = "خطر بهمن",
                    metricText = "بهمن سطح $lvl",
                    riskVal = maxAvalanche
                )
            )
            if (primaryIcon == null) primaryIcon = androidx.compose.material.icons.Icons.Default.Landscape
        }

        // 4. Whiteout / Visibility — central visibility thresholds (1 km danger / 4 km caution) or index
        val visLevel = RiskPolicy.visibility(minVis, null)
        val isVisTriggered = (visLevel != null && visLevel.isAtLeast(requiredLevel)) ||
            RiskPolicy.hazardIndex(maxWhiteout).isAtLeast(requiredLevel)
        if (isVisTriggered) {
            hasVisibilityHazard = true
            val visVal = when {
                minVis == null -> "نامشخص"
                minVis >= 1000.0 -> PersianDateHelper.formatToPersianDigits(
                    String.format(java.util.Locale.US, "%.1f", minVis / 1000.0)
                ) + " کیلومتر"
                else -> PersianDateHelper.formatToPersianDigits(
                    String.format(java.util.Locale.US, "%.0f", minVis)
                ) + " متر"
            }
            hazardItems.add(
                HazardDetailItem(
                    icon = WeatherMetricIcons.Fog,
                    name = "وایت‌اوت و مه",
                    metricText = if (minVis == null) "دید نامشخص" else "دید $visVal",
                    riskVal = maxWhiteout
                )
            )
            if (primaryIcon == null) primaryIcon = WeatherMetricIcons.Fog
        }

        // 5. Frostbite / Severe Cold — shared apparent-temperature bands or index
        val chillLevel = validWindChills.map { RiskPolicy.coldApparent(it) }
            .maxByOrNull { it.severity }
        val isColdTriggered = chillLevel?.isAtLeast(requiredLevel) == true ||
            RiskPolicy.hazardIndex(maxFrostbite).isAtLeast(requiredLevel)
        if (isColdTriggered) {
            hasColdHazard = true
            val chillMetricText = minWindChill?.let { chill ->
                val absChill = kotlin.math.abs(chill)
                val chillVal = PersianDateHelper.formatToPersianDigits(
                    String.format(java.util.Locale.US, "%.0f", absChill)
                )
                val chillSign = if (chill < 0) "−" else ""
                "سوزباد $chillSign$chillVal درجه"
            } ?: "سوزباد نامشخص"
            hazardItems.add(
                HazardDetailItem(
                    icon = WeatherMetricIcons.WindChill,
                    name = "سوزباد و افت دما",
                    metricText = chillMetricText,
                    riskVal = maxFrostbite
                )
            )
            if (primaryIcon == null) primaryIcon = WeatherMetricIcons.WindChill
        }

        // Fallbacks
        if (hazardItems.isEmpty()) {
            val worstHour = block.maxByOrNull { it.riskLevel?.severity ?: -1 }
            val centralLabels = worstHour?.let { hour ->
                hour.riskLevel?.let { level -> hourlyRiskLabelsAt(hour.risks, level) }
            }.orEmpty()
            val fallbackName = when {
                centralLabels.isNotEmpty() -> centralLabels
                targetStatus == com.example.ui.util.SafetyStatus.RED -> "طوفان و ناپایداری حاد جوی"
                else -> "تغییرات دما و باد"
            }
            val fallbackIcon = if (targetStatus == com.example.ui.util.SafetyStatus.RED) androidx.compose.material.icons.Icons.Default.GppBad else androidx.compose.material.icons.Icons.Default.Warning
            val pRiskVal = PersianDateHelper.formatToPersianDigits(maxRiskIndex)
            hazardItems.add(
                HazardDetailItem(
                    icon = fallbackIcon,
                    name = fallbackName,
                    metricText = "ریسک $pRiskVal٪",
                    riskVal = maxRiskIndex
                )
            )
            primaryIcon = fallbackIcon
        }

        if (primaryIcon == null) {
            primaryIcon = if (targetStatus == com.example.ui.util.SafetyStatus.RED) androidx.compose.material.icons.Icons.Default.GppBad else androidx.compose.material.icons.Icons.Default.Warning
        }

        val mainHazardName = when {
            hazardItems.isEmpty() -> "تغییرات ناپایدار جوی"
            hazardItems.size == 1 -> hazardItems.first().name
            hazardItems.size == 2 -> "${hazardItems[0].name} + ${hazardItems[1].name}"
            else -> {
                val pCount = PersianDateHelper.formatToPersianDigits(hazardItems.size)
                "مخاطرات چندگانه ($pCount عامل)"
            }
        }
        val isMultiHazardSynergy = hazardItems.size >= 2 ||
            (maxRiskIndex >= 60 && hasWindHazard && (hasColdHazard || hasVisibilityHazard))

        val actionRecommendation = if (targetStatus == com.example.ui.util.SafetyStatus.RED) {
            when {
                isMultiHazardSynergy -> "صعود را فوراً متوقف کرده و به سرعت به پناهگاه یا ترازهای پایین‌تر فرار کنید."
                hasThunderHazard -> "صعود را اکیداً متوقف کرده و به سرعت به پناهگاه یا ترازهای پایین‌تر فرار کنید."
                hasAvalancheHazard -> "از شیب‌های بالای ۳۰ درجه و دیواره‌های برف‌گیر کاملاً فاصله بگیرید."
                hasWindHazard -> "صعود را متوقف کنید؛ از خط‌الرأس‌های بادگیر خارج شده و فرار کنید."
                else -> "شرایط جوی بسیار خطرناک است. صعود را متوقف کرده و در مکان امن مستقر شوید."
            }
        } else {
            when {
                isMultiHazardSynergy -> "پوشش چندلایه گورتکس و لایه‌های گرمایشی کامل داشته باشید و زمان صعود را کوتاه کنید."
                hasVisibilityHazard -> "تجهیزات کامل مسیریابی (GPS) و چراغ پیشانی همراه داشته باشید و با احتیاط حرکت کنید."
                hasColdHazard -> "پوشش چندلایه گورتکس، دستکش پر و لایه‌های گرمایشی کامل همراه داشته باشید."
                else -> "با احتیاط کامل صعود کنید؛ شرایط را مداوم پایش کرده و تجهیزات کامل همراه داشته باشید."
            }
        }

        RawAlert(
            status = targetStatus,
            maxRiskIndex = maxRiskIndex,
            timeRangeText = timeRangeText,
            mainHazardName = mainHazardName,
            hazardItems = hazardItems,
            isMultiHazardSynergy = isMultiHazardSynergy,
            actionRecommendation = actionRecommendation,
            primaryIcon = primaryIcon
        )
    }

    return rawList.groupBy { Triple(it.status, it.mainHazardName, it.actionRecommendation) }
        .map { (key, group) ->
            val combinedItems = group.flatMap { it.hazardItems }.distinctBy { it.name }
            val highestRisk = group.maxOf { it.maxRiskIndex }
            val hasSynergy = group.any { it.isMultiHazardSynergy }
            HourlySafetyAlert(
                status = key.first,
                maxRiskIndex = highestRisk,
                timeRanges = group.map { it.timeRangeText }.distinct(),
                mainHazardName = key.second,
                hazardItems = combinedItems,
                isMultiHazardSynergy = hasSynergy,
                actionRecommendation = key.third,
                primaryIcon = group.first().primaryIcon
            )
        }
}

@Composable
fun ClimbingSafetyCard(
    viewModel: WeatherViewModel,
    current: com.example.data.remote.CurrentWeather,
    hourly: com.example.data.remote.HourlyData?,
    altitude: Int,
    mountain: com.example.data.local.MountainEntity,
    minutely15: com.example.data.remote.Minutely15Data? = null,
    units: com.example.data.remote.WeatherUnits? = null,
    daily: com.example.data.remote.DailyData? = null,
    apiUtcOffsetSeconds: Int? = null,
    minuteTick: Long = 0L
) {
    val isDark = MaterialTheme.colorScheme.background.isDark
    val isPremium by viewModel.isPremium.collectAsStateWithLifecycle()

    // Shared minute clock (passed from HomeScreenContent) — replaces the
    // per-card timer; at most one re-evaluation per real minute.
    val timeTick = minuteTick

    val mainReport = remember(current, hourly, daily, altitude, mountain, minutely15, units, timeTick, apiUtcOffsetSeconds) {
        // زنجیرهی آفست استاندارد — متادیتای DST-aware پاسخ Open-Meteo اولویت دارد
        val offsetHours = com.example.ui.util.AstronomicalCalculator.resolvePeakOffset(
            apiUtcOffsetSeconds = apiUtcOffsetSeconds,
            name = mountain.name,
            latitude = mountain.latitude,
            longitude = mountain.longitude
        )
        
        val adjMainCurrent = MountaineeringHelper.createAdjustedCurrentWeatherForAltitude(
            cur = current,
            hourly = hourly,
            mountainAltitude = mountain.altitude,
            targetAltitude = altitude,
            mountainName = mountain.name,
            lat = mountain.latitude,
            lon = mountain.longitude,
            apiUtcOffsetSeconds = apiUtcOffsetSeconds,
            units = units
        )

        MountaineeringHelper.evaluateSafety(
            current = adjMainCurrent,
            hourly = hourly,
            daily = daily,
            altitudeOverride = altitude,
            slopeAngle = mountain.slopeAngle,
            aspect = mountain.aspect,
            offsetHours = offsetHours,
            minutely15 = minutely15,
            summitElevation = mountain.altitude.toDouble(),
            baseElevation = (mountain.altitude - 1500.0).coerceAtLeast(1000.0),
            units = units,
            latitude = mountain.latitude,
            longitude = mountain.longitude
        )
    }

    val upcomingHoursRisks = remember(current, hourly, daily, altitude, mountain, minutely15, units, timeTick, apiUtcOffsetSeconds) {
        if (hourly == null) emptyList<UpcomingHourRisk>() else {
            val offsetHours = com.example.ui.util.AstronomicalCalculator.resolvePeakOffset(
                apiUtcOffsetSeconds = apiUtcOffsetSeconds,
                name = mountain.name,
                latitude = mountain.latitude,
                longitude = mountain.longitude
            )
            val currentHourIdx = MountaineeringHelper.findHourlyIndexForCurrent(current, hourly, offsetHours)
            if (currentHourIdx < 0) {
                emptyList()
            } else {
            val startIdx = currentHourIdx
            val endIdx = (startIdx + 24).coerceAtMost(hourly.time.size)

            val tempUnit = units?.temperature2m ?: "°C"
            val windUnit = units?.windSpeed10m ?: "km/h"
            val wind80Unit = units?.windSpeed80m ?: units?.windSpeed10m ?: "km/h"
            val gustUnit = units?.windGusts10m ?: units?.windSpeed10m ?: "km/h"
            val precipUnit = units?.precipitation ?: "mm"
            val snowUnit = units?.snowfall ?: "cm"
            val sourceElev = mountain.altitude.toDouble()
            val targetElev = altitude.toDouble()

            // Current hour uses the live observed current weather, adjusted with
            // the exact same relative-layer/lapse contract as the main card.
            val adjMainCurrent = MountaineeringHelper.createAdjustedCurrentWeatherForAltitude(
                cur = current,
                hourly = hourly,
                mountainAltitude = mountain.altitude,
                targetAltitude = altitude,
                mountainName = mountain.name,
                lat = mountain.latitude,
                lon = mountain.longitude,
                apiUtcOffsetSeconds = apiUtcOffsetSeconds,
                units = units
            )

            fun adjustedHourlyAsCurrent(hourIdx: Int): com.example.data.remote.CurrentWeather =
                MountaineeringHelper.createAdjustedHourlyCurrentForAltitude(
                    hourly = hourly,
                    hourIdx = hourIdx,
                    fallbackTime = current.time,
                    mountainAltitude = mountain.altitude,
                    targetAltitude = altitude,
                    mountainName = mountain.name,
                    lat = mountain.latitude,
                    lon = mountain.longitude,
                    apiUtcOffsetSeconds = apiUtcOffsetSeconds,
                    units = units
                )

            (startIdx until endIdx).map { i ->
                val isCurrentHour = (i == currentHourIdx)
                val simulatedCurrent = if (isCurrentHour) adjMainCurrent else adjustedHourlyAsCurrent(i)

                // simulatedCurrent stays in the API response's source units so
                // evaluateSafety can normalize it once; every hourly-risk/UI
                // field below is explicitly normalized to metric once here and
                // missing/corrupt observations remain null instead of defaults.
                val adjTemp = MountaineeringHelper.normalizeTemperatureOrNull(
                    simulatedCurrent.temperature2m,
                    tempUnit
                )
                val adjWind10 = MountaineeringHelper.normalizeWindSpeedOrNull(
                    simulatedCurrent.windSpeed10m,
                    windUnit
                )
                val rawWind80 = simulatedCurrent.windSpeed80m
                // The altitude-adjusted current already derived a valid 80m wind
                // when the source layer was absent and preserved corrupt-present
                // observations as null; never re-fabricate a corrupt remains here.
                val adjWind80 = rawWind80?.let {
                    MountaineeringHelper.normalizeWindSpeedOrNull(it, wind80Unit)
                }
                val capeVal = when {
                    simulatedCurrent.cape != null ->
                        MountaineeringHelper.sanitizeCapeOrNull(simulatedCurrent.cape)
                    else -> MountaineeringHelper.sanitizeCapeOrNull(hourly.cape?.getOrNull(i))
                }
                val rawGust = simulatedCurrent.windGusts10m
                val adjGusts = rawGust?.let {
                    MountaineeringHelper.normalizeWindSpeedOrNull(it, gustUnit)
                }
                val adjPressure = MountaineeringHelper.validPressureHpa(simulatedCurrent.surfacePressure)
                val humidityVal = MountaineeringHelper.sanitizeHumidityOrNull(
                    simulatedCurrent.relativeHumidity2m
                )
                val isNightHour = simulatedCurrent.isDay == 0
                val adjApparent = when {
                    simulatedCurrent.apparentTemperature != null ->
                        MountaineeringHelper.normalizeTemperatureOrNull(
                            simulatedCurrent.apparentTemperature,
                            tempUnit
                        )
                    else -> MountaineeringHelper.calculateApparentTemperatureOrNull(
                        temp = adjTemp,
                        windSpeed = adjWind10,
                        humidityPct = humidityVal,
                        isNight = isNightHour
                    )
                }
                val finalWeatherCode = simulatedCurrent.weatherCode.takeIf { it in 0..99 }
                    ?: hourly.weatherCode?.getOrNull(i)?.takeIf { it in 0..99 }
                val resolvedVisibility = MountaineeringHelper.resolveVisibilityMeters(
                    primary = simulatedCurrent.visibility,
                    fallback = if (isCurrentHour) hourly.visibility?.getOrNull(i) else null
                )
                val precipMm = MountaineeringHelper.normalizePrecipitationOrNull(
                    simulatedCurrent.precipitation,
                    precipUnit
                )
                val precipProb = MountaineeringHelper.sanitizeProbabilityPercentOrNull(
                    hourly.precipitationProbability?.getOrNull(i)
                )
                val snowfallRate = MountaineeringHelper.normalizeSnowfallCmOrNull(
                    simulatedCurrent.snowfall,
                    snowUnit
                )
                val snowDepthCm = MountaineeringHelper.normalizeSnowDepthCmOrNull(
                    simulatedCurrent.snowDepth ?: hourly.snowDepth?.getOrNull(i),
                    units?.snowDepth ?: "m"
                )
                val phaseTempC = when {
                    adjTemp == null -> null
                    humidityVal != null -> MountaineeringHelper.wetBulbTemp(adjTemp, humidityVal)
                    else -> adjTemp
                }
                val hasSnowCover = (snowDepthCm != null && snowDepthCm > 0.0) ||
                    (snowfallRate != null && snowfallRate > 0.0) ||
                    (precipMm != null && precipMm > 0.0 && phaseTempC != null && phaseTempC <= 0.5)

                val timeString = hourly.time.getOrNull(i) ?: ""
                val hourText = parseGoldenHourMinute(timeString)
                val formattedHourText = hourText
                    ?.let { PersianDateHelper.formatToPersianDigits(it) }
                    ?: "نامشخص"

                val rawHourlyUv = MountaineeringHelper.calculateResolvedUvIndexOrNull(
                    current = simulatedCurrent.copy(time = timeString),
                    hourly = hourly,
                    altitude = altitude,
                    mountainAltitude = mountain.altitude,
                    snowCover = hasSnowCover,
                    snowfallRate = snowfallRate,
                    hourlyIndex = i,
                    daily = daily,
                    offsetHours = offsetHours
                )
                val hourlyRisks = evaluateHourlyRisks(
                    tempC = adjTemp,
                    apparentC = adjApparent,
                    windSpeedKmh = adjWind80,
                    windGustKmh = adjGusts,
                    altitudeM = altitude,
                    humidityPct = humidityVal,
                    precipitationMm = precipMm,
                    precipProbabilityPct = precipProb,
                    snowfallCm = snowfallRate,
                    visibilityMeters = resolvedVisibility,
                    cloudCoverPct = simulatedCurrent.cloudCover,
                    freezingLevelM = MountaineeringHelper.validFreezingLevelMeters(
                        hourly.freezingLevelHeight?.getOrNull(i)
                    ),
                    uvIndex = rawHourlyUv,
                    isNight = isNightHour,
                    capeJKg = capeVal,
                    weatherCode = finalWeatherCode,
                    pressureHpa = adjPressure
                )

                val hourlyReport = MountaineeringHelper.evaluateSafety(
                    current = simulatedCurrent.copy(visibility = resolvedVisibility),
                    hourly = hourly,
                    daily = daily,
                    altitudeOverride = altitude,
                    hourIndexOverride = i,
                    slopeAngle = mountain.slopeAngle,
                    aspect = mountain.aspect,
                    offsetHours = offsetHours,
                    // The 15-minute nowcast portal is defined only for the live
                    // current slot; future-hour reports use the same hourly
                    // fallback contract as HourlyForecastSection.
                    minutely15 = if (isCurrentHour) minutely15 else null,
                    useMinutely15 = isCurrentHour,
                    summitElevation = mountain.altitude.toDouble(),
                    baseElevation = (mountain.altitude - 1500.0).coerceAtLeast(1000.0),
                    units = units,
                    latitude = mountain.latitude,
                    longitude = mountain.longitude
                )
                val engineLevel = RiskAggregation.of(hourlyReport.status)
                val centralLevel = hourlyRisks.overall
                val combinedLevel: RiskLevel? = when {
                    centralLevel == null && engineLevel == RiskLevel.SAFE -> null
                    else -> RiskAggregation.combine(hourlyReport.status, listOf(centralLevel))
                }
                UpcomingHourRisk(
                    index = i,
                    timeString = timeString,
                    hourText = formattedHourText,
                    status = combinedLevel?.let { safetyStatusOf(it) },
                    riskLevel = combinedLevel,
                    risks = hourlyRisks,
                    report = hourlyReport,
                    temp = adjTemp,
                    windSpeed = adjWind80,
                    weatherCode = finalWeatherCode,
                    isDay = simulatedCurrent.isDay,
                    precipProb = precipProb
                )
            }
            }
        }
    }

    var selectedHourTimeString by rememberSaveable(mountain.id, altitude) { mutableStateOf("") }

    // The card color follows the same worst-of-hour evaluation used by the
    // hourly forecast cards, so both surfaces can never disagree.
    val selectedHourRisk = remember(upcomingHoursRisks, selectedHourTimeString) {
        if (upcomingHoursRisks.isEmpty()) null
        else upcomingHoursRisks.find { it.timeString == selectedHourTimeString }
            ?: upcomingHoursRisks.firstOrNull()
    }

    val report = selectedHourRisk?.report ?: mainReport

    val isCurrentSelected = selectedHourRisk == null ||
        selectedHourRisk.index == upcomingHoursRisks.firstOrNull()?.index
    val effectiveRiskLevel: RiskLevel? = if (selectedHourRisk != null) {
        selectedHourRisk.riskLevel
    } else {
        RiskAggregation.of(report.status)
    }
    val engineRiskLevel = RiskAggregation.of(report.status)
    val centralWorse = selectedHourRisk?.riskLevel != null && effectiveRiskLevel != null &&
        effectiveRiskLevel.severity > engineRiskLevel.severity
    val centralReason = if (centralWorse && effectiveRiskLevel != null) {
        selectedHourRisk?.risks?.let { hourlyRiskLabelsAt(it, effectiveRiskLevel) }.orEmpty()
    } else ""
    val displayDescription = if (centralReason.isNotEmpty()) {
        val levelLabel = effectiveRiskLevel?.let { hourlyRiskLabel(it) } ?: "نامشخص"
        "تحلیل مرکزی: $centralReason در سطح $levelLabel قرار دارد.\n${report.description}"
    } else {
        report.description
    }
    val displayTitle = when {
        centralWorse && effectiveRiskLevel != null -> when (effectiveRiskLevel) {
            RiskLevel.DANGER -> "شرایط صعود غیرایمن (بحرانی)"
            RiskLevel.CAUTION -> "صعود نیازمند تدابیر ایمنی ویژه"
            RiskLevel.SAFE -> report.title
        }
        selectedHourRisk != null && effectiveRiskLevel == null -> "وضعیت صعود نامشخص (داده ناقص)"
        else -> report.title
    }
    val displayRiskScore = maxOf(
        report.riskScore,
        effectiveRiskLevel?.let { RiskAggregation.floorScore(it) } ?: 0
    )
    val displayRiskCategory = when {
        centralWorse && effectiveRiskLevel != null -> when (effectiveRiskLevel) {
            RiskLevel.DANGER -> "ریسک بسیار بالا / ممنوعیت شدید"
            RiskLevel.CAUTION -> "ریسک کم به متوسط / نیازمند مراقبت"
            RiskLevel.SAFE -> report.riskCategory
        }
        selectedHourRisk != null && effectiveRiskLevel == null -> "وضعیت نامشخص / داده ناقص"
        else -> report.riskCategory
    }

    // Minutely precipitation phase & intensity, aligned with the condition core.
    val minutelyPrecipIntensity = report.minutelyPrecipitationIntensity
    val minutelyPrecipActive = minutelyPrecipIntensity != "نامشخص" &&
        !minutelyPrecipIntensity.startsWith("بدون بارش")
    val activeMinutelyIdx = MountaineeringHelper.findActiveMinutelyIndex(minutely15, current.time)
    val minutelyPhaseCode = minutely15?.weatherCode?.getOrNull(activeMinutelyIdx)
        ?.takeIf { it in 0..99 }
        ?: selectedHourRisk?.weatherCode
    val minutelyPhaseTemp = minutely15?.temperature2m?.getOrNull(activeMinutelyIdx)?.let {
        MountaineeringHelper.normalizeTemperatureOrNull(it, units?.temperature2m ?: "°C")
    } ?: selectedHourRisk?.temp
    val minutelyIsSnowPhase = WeatherCodeHelper.isSnowOrIcePrecipitation(minutelyPhaseCode, minutelyPhaseTemp)
    val minutelyIsMixPhase = minutelyPhaseCode != null && minutelyPhaseCode in setOf(56, 57, 66, 67)
    val minutelyIsHailPhase = minutelyPhaseCode != null && minutelyPhaseCode in setOf(96, 99)
    val minutelyIsThunderPhase = minutelyPhaseCode == 95
    val minutelyPrecipIcon = when {
        !minutelyPrecipActive -> WeatherMetricIcons.Cloud
        minutelyIsThunderPhase -> WeatherMetricIcons.Thunderstorm
        minutelyPrecipIntensity.contains("یخ") || minutelyIsMixPhase -> WeatherMetricIcons.Mix
        minutelyPrecipIntensity.contains("تگرگ") || minutelyIsHailPhase -> WeatherMetricIcons.Hail
        minutelyPrecipIntensity.contains("برف") || minutelyIsSnowPhase ->
            if (minutelyPrecipIntensity.startsWith("شدید")) WeatherMetricIcons.HeavySnow else WeatherMetricIcons.Snow
        minutelyPrecipIntensity.startsWith("شدید") -> WeatherMetricIcons.HeavyRain
        minutelyPrecipIntensity.startsWith("ضعیف") -> WeatherMetricIcons.LightRain
        else -> WeatherMetricIcons.Rain
    }

    val visibleHoursRisks = remember(upcomingHoursRisks, isPremium) {
        if (isPremium) upcomingHoursRisks else upcomingHoursRisks.take(6)
    }
    val lockedHoursRisks = remember(upcomingHoursRisks, isPremium) {
        if (isPremium) emptyList() else upcomingHoursRisks.drop(6)
    }

    val redAlertItems = remember(visibleHoursRisks, altitude) {
        buildHourlyAlerts(visibleHoursRisks, com.example.ui.util.SafetyStatus.RED)
    }
    val yellowAlertItems = remember(visibleHoursRisks, altitude) {
        buildHourlyAlerts(visibleHoursRisks, com.example.ui.util.SafetyStatus.YELLOW)
    }

    val lockedRedAlertItems = remember(lockedHoursRisks, altitude) {
        buildHourlyAlerts(lockedHoursRisks, com.example.ui.util.SafetyStatus.RED)
    }
    val lockedYellowAlertItems = remember(lockedHoursRisks, altitude) {
        buildHourlyAlerts(lockedHoursRisks, com.example.ui.util.SafetyStatus.YELLOW)
    }
    val totalLockedAlertCount = remember(lockedRedAlertItems, lockedYellowAlertItems) {
        lockedRedAlertItems.sumOf { it.timeRanges.size } + lockedYellowAlertItems.sumOf { it.timeRanges.size }
    }

    val scTextColor = if (isDark) Color.White else Color(0xFF1E293B)
    val scSubTextColor = if (isDark) Color.White.copy(alpha = 0.5f) else Color(0xFF576A80)
    val scDividerColor = if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.08f)
    val scCyanAccent = if (isDark) Color(0xFF00FFE0) else Color(0xFF0F766E)
    val scPremiumGold = if (isDark) Color(0xFFFFD700) else Color(0xFF9A6A00)

    val glowTone = RiskPalette.tone(effectiveRiskLevel, isDark)
    val glowColor = glowTone.tint

    val bgGradient = Brush.verticalGradient(
        RiskPalette.surfaceGradient(effectiveRiskLevel, isDark)
    )

    val icon = when (effectiveRiskLevel) {
        RiskLevel.SAFE -> Icons.Default.CheckCircle
        RiskLevel.CAUTION -> Icons.Default.Warning
        RiskLevel.DANGER -> Icons.Default.GppBad
        null -> Icons.Default.Info
    }

    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("climbing_safety_status_card"),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.2.dp, glowColor.copy(alpha = if (isDark) 0.35f else 0.55f)),
            colors = CardDefaults.cardColors(containerColor = Color.Transparent)
        ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(bgGradient)
                .padding(22.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Main Status Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(glowColor.copy(alpha = 0.12f))
                            .border(1.dp, glowColor.copy(alpha = 0.25f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = "Safety Status Indicator",
                            tint = glowColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isCurrentSelected) 
                                "ارزیابی هوشمند ایمنی صعود (زمان فعلی)" 
                            else {
                                val selHour = upcomingHoursRisks.find { it.timeString == selectedHourTimeString }
                                "ارزیابی هوشمند ایمنی صعود (ساعت ${selHour?.hourText ?: ""})"
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scSubTextColor
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = displayTitle,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Black,
                            color = glowColor
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Dedicated line for the status indicator badge
                Surface(
                    shape = RoundedCornerShape(100),
                    color = glowColor.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, glowColor.copy(alpha = 0.35f)),
                    modifier = Modifier.padding(horizontal = 2.dp)
                ) {
                    Text(
                        text = when (effectiveRiskLevel) {
                            RiskLevel.SAFE -> "وضعیت صعود: آزاد (سبز)"
                            RiskLevel.CAUTION -> "وضعیت صعود: با احتیاط و هشدار (زرد)"
                            RiskLevel.DANGER -> "وضعیت صعود: ممنوع و خطرناک (قرمز)"
                            null -> "وضعیت صعود: نامشخص (داده ناقص)"
                        },
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        color = glowColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }

                // 24h Future Horizon Risk Watch & Timeline (Partially available to free, fully to premium)
                if (upcomingHoursRisks.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = "رادار زمانی پایش ریسک صعود (۲۴ ساعت آینده):",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        color = scCyanAccent,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                    )
                    
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        itemsIndexed(upcomingHoursRisks) { index, hourRisk ->
                            val isLocked = !isPremium && index >= 6
                            val isFirst = upcomingHoursRisks.firstOrNull()?.timeString == hourRisk.timeString
                            val isSelected = selectedHourRisk?.timeString == hourRisk.timeString
                            
                            val itemColor = RiskPalette.tint(
                                if (isLocked) null else hourRisk.riskLevel,
                                isDark
                            )
                            
                            val bgAlpha = if (isSelected) {
                                if (isDark) 0.24f else 0.18f
                            } else {
                                if (isDark) 0.08f else 0.04f
                            }
                            val borderStrokeWidth = if (isSelected) 2.dp else 1.dp
                            val borderAlpha = if (isSelected) 0.85f else 0.25f
                            
                            val isSnowPrecip = hourRisk.weatherCode?.let { WeatherCodeHelper.isSnowOrIcePrecipitation(it, hourRisk.temp) } == true
                            val precipIcon = if (hourRisk.weatherCode == null || hourRisk.weatherCode !in 0..99) {
                                WeatherMetricIcons.Cloud
                            } else {
                                WeatherCodeHelper.getPrecipitationTypeIcon(hourRisk.weatherCode, hourRisk.temp)
                            }
                            val precipTint = when {
                                isLocked -> scSubTextColor.copy(alpha = 0.65f)
                                (hourRisk.precipProb ?: 0) > 0 -> getPrecipitationAccentColor(active = true, isSnow = isSnowPrecip)
                                else -> scSubTextColor.copy(alpha = 0.65f)
                            }

                            Column(
                                modifier = Modifier
                                    .width(72.dp)
                                    .height(138.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(itemColor.copy(alpha = bgAlpha))
                                    .border(
                                        borderStrokeWidth,
                                        if (isSelected) itemColor else itemColor.copy(alpha = borderAlpha),
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        if (isLocked) {
                                            viewModel.triggerBilling(true)
                                        } else {
                                            selectedHourTimeString = if (isSelected) "" else hourRisk.timeString
                                        }
                                    }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                // Hour or "Now"
                                Text(
                                    text = if (isFirst) "الان" else hourRisk.hourText,
                                    fontSize = 10.sp,
                                    fontWeight = if (isSelected) FontWeight.Black else FontWeight.Bold,
                                    color = if (isSelected) itemColor else scTextColor
                                )
                                
                                // Weather Icon
                                Icon(
                                    imageVector = WeatherCodeHelper.getIcon(
                                        hourRisk.weatherCode ?: WeatherCodeHelper.UNKNOWN_CODE,
                                        hourRisk.isDay
                                    ),
                                    contentDescription = null,
                                    tint = if (isSelected) itemColor else scSubTextColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                
                                // Temperature (1 Decimal Precision)
                                val tempValue = hourRisk.temp
                                val tempText = if (tempValue != null && tempValue.isFinite()) {
                                    val hTempAbs = PersianDateHelper.formatToPersianDigits(
                                        String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(tempValue))
                                    )
                                    val hTempSign = if (tempValue < 0) "-" else ""
                                    "\u200E$hTempSign$hTempAbs°"
                                } else {
                                    "نامشخص"
                                }
                                Text(
                                    text = tempText,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Black,
                                    color = scTextColor
                                )

                                // Precipitation probability with rain/snow type icon
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        imageVector = precipIcon,
                                        contentDescription = if (isSnowPrecip) "احتمال برف" else "احتمال بارش",
                                        tint = precipTint,
                                        modifier = Modifier.size(10.dp)
                                    )
                                    Text(
                                        text = hourRisk.precipProb?.let { "٪${PersianDateHelper.formatToPersianDigits(it)}" } ?: "—",
                                        fontSize = 8.5.sp,
                                        fontWeight = if ((hourRisk.precipProb ?: 0) > 0 && !isLocked) FontWeight.Black else FontWeight.Medium,
                                        color = precipTint
                                    )
                                }

                                // Wind
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        imageVector = WeatherMetricIcons.Wind,
                                        contentDescription = null,
                                        tint = scSubTextColor.copy(alpha = 0.7f),
                                        modifier = Modifier.size(10.dp)
                                    )
                                    Text(
                                        text = hourRisk.windSpeed
                                            ?.takeIf { it.isFinite() && it >= 0.0 }
                                            ?.let { speed ->
                                                PersianDateHelper.formatToPersianDigits(
                                                    String.format(java.util.Locale.US, "%.0f", speed)
                                                )
                                            } ?: "نامشخص",
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = scSubTextColor
                                    )
                                }
                                
                                // Bottom Indicator: Glowing Lock Badge for locked, Dot for unlocked
                                Box(
                                    modifier = Modifier.height(22.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isLocked) {
                                        val lockColor = scPremiumGold
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .clip(RoundedCornerShape(100))
                                                .background(lockColor.copy(alpha = 0.20f))
                                                .border(1.dp, lockColor.copy(alpha = 0.5f), RoundedCornerShape(100)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Lock,
                                                contentDescription = "PRO Locked",
                                                tint = lockColor,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(RoundedCornerShape(100))
                                                .background(itemColor)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    
                    val bottomGuideText = when {
                        !isPremium -> "پایش ۶ ساعت آینده رایگان است. جهت دسترسی به پایش ۲۴ ساعته کامل، پایش زنده ۱۵ دقیقه‌ای و ۶ شاخص تخصصی ریسک، اشتراک پرو را فعال کنید."
                        isCurrentSelected -> "برای پایش رادار و محاسبات هوشمندِ ریسک در هر ساعت، روی خانه آن ساعت کلیک کنید."
                        else -> {
                            val selHour = upcomingHoursRisks.find { it.timeString == selectedHourTimeString }
                            "در حال نمایش داده‌های پردازش‌شده برای ساعت ${selHour?.hourText ?: ""}. جهت بازگشت به زمان فعلی، دوباره روی آن کلیک کنید."
                        }
                    }
                    Text(
                        text = bottomGuideText,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (!isPremium) scPremiumGold else scSubTextColor,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                // High-fidelity Risk Index Visual progress/gauge bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (isDark) Color.White.copy(alpha = 0.02f) else Color.White.copy(alpha = 0.45f))
                        .border(1.dp, if (isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                        .padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                imageVector = WeatherMetricIcons.Pressure,
                                contentDescription = null,
                                tint = scSubTextColor,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "شاخص همه‌جانبه ریسک اتمسفر (R.I):",
                                fontSize = 10.5.sp,
                                color = scSubTextColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "ضریب ${PersianDateHelper.formatToPersianDigits(displayRiskScore)} از ۱۰۰",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black,
                            color = glowColor
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    
                    // Segmented signal-bar level gauge
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val activeSegments = when (effectiveRiskLevel) {
                            RiskLevel.SAFE -> {
                                val score = displayRiskScore.coerceIn(0, 29)
                                (1 + (score.toFloat() / 29f * 2f)).toInt().coerceIn(1, 3)
                            }
                            RiskLevel.CAUTION -> {
                                val score = (displayRiskScore - 30).coerceIn(0, 29)
                                (4 + (score.toFloat() / 29f * 2f)).toInt().coerceIn(4, 6)
                            }
                            RiskLevel.DANGER -> {
                                val score = (displayRiskScore - 60).coerceIn(0, 40)
                                (7 + (score.toFloat() / 40f * 3f)).toInt().coerceIn(7, 10)
                            }
                            null -> 0
                        }
                        val safeSegmentColor = RiskPalette.tint(RiskLevel.SAFE, isDark)
                        val cautionSegmentColor = RiskPalette.tint(RiskLevel.CAUTION, isDark)
                        val dangerSegmentColor = RiskPalette.tint(RiskLevel.DANGER, isDark)
                        for (i in 0 until 10) {
                            val isActive = i < activeSegments
                            val baseColor = when {
                                i < 3 -> safeSegmentColor
                                i < 6 -> cautionSegmentColor
                                else -> dangerSegmentColor
                            }
                            val segmentColor = if (isActive) baseColor else baseColor.copy(alpha = if (isDark) 0.12f else 0.18f)
                            val segmentBg = if (isActive) segmentColor else Color.Transparent
                            val segmentBorder = if (!isActive) BorderStroke(0.8.dp, segmentColor.copy(alpha = 0.35f)) else null
                            
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(12.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(segmentBg)
                                    .let { 
                                        if (segmentBorder != null) it.border(segmentBorder, RoundedCornerShape(3.dp)) else it
                                    }
                            )
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(glowColor.copy(alpha = if (isDark) 0.12f else 0.08f))
                            .border(1.dp, glowColor.copy(alpha = if (isDark) 0.35f else 0.25f), RoundedCornerShape(12.dp))
                            .padding(vertical = 10.dp, horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = displayRiskCategory,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Black,
                            color = glowColor
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Factor Breakdown (تجزیه شفاف و گرافیکی اجزای تشکیل‌دهنده ریسک R.I)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isDark) Color.Black.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.04f))
                            .border(0.8.dp, if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.06f), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "سهم اجزای تشکیل‌دهنده شاخص ریسک (Factor Breakdown):",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = scSubTextColor
                        )

                        val visStr = when {
                            !report.visibilityMeters.isFinite() || report.visibilityMeters < 0.0 -> "نامشخص"
                            report.visibilityMeters >= 1000.0 -> "\u200E" + PersianDateHelper.formatToPersianDigits(
                                String.format(java.util.Locale.US, "%.1f", report.visibilityMeters / 1000.0)
                            ) + " کیلومتر"
                            else -> "\u200E" + PersianDateHelper.formatToPersianDigits(
                                String.format(java.util.Locale.US, "%.0f", report.visibilityMeters)
                            ) + " متر"
                        }
                        val windStr = if (report.windSpeedKmH.isFinite() && report.windSpeedKmH >= 0.0) {
                            "\u200E" + PersianDateHelper.formatToPersianDigits(
                                String.format(java.util.Locale.US, "%.0f", report.windSpeedKmH)
                            ) + " ک.م/س"
                        } else "نامشخص"
                        val chillStr = if (report.windChillC.isFinite()) {
                            "\u200E" + PersianDateHelper.formatToPersianDigits(
                                String.format(java.util.Locale.US, "%.0f", report.windChillC)
                            ) + "°C"
                        } else "نامشخص"
                        val avalancheLvl = PersianDateHelper.formatToPersianDigits(
                            MountaineeringHelper.avalancheDangerLevel(report.avalancheRisk)
                        )
                        val uvStr = when {
                            report.isNight -> "شب (بدون تابش)"
                            report.uvIndexValue == null -> "نامشخص"
                            else -> "\u200E" + PersianDateHelper.formatToPersianDigits(
                                String.format(java.util.Locale.US, "%.1f", report.uvIndexValue)
                            )
                        }

                        val hazardFactors = listOf(
                            HazardDetailItem(WeatherMetricIcons.Thunderstorm, "رعدوبرق", PersianDateHelper.formatToPersianDigits("${report.lightningRisk}٪"), report.lightningRisk),
                            HazardDetailItem(WeatherMetricIcons.Wind, "باد و تندباد", PersianDateHelper.formatToPersianDigits("$windStr (${report.windRisk}٪)"), report.windRisk),
                            HazardDetailItem(WeatherMetricIcons.Fog, "وایت‌اوت و دید", PersianDateHelper.formatToPersianDigits("$visStr (${report.whiteoutRisk}٪)"), report.whiteoutRisk),
                            HazardDetailItem(WeatherMetricIcons.WindChill, "سرمازدگی", PersianDateHelper.formatToPersianDigits("$chillStr (${report.frostbiteRisk}٪)"), report.frostbiteRisk),
                            HazardDetailItem(Icons.Default.Landscape, "مخاطره بهمن", PersianDateHelper.formatToPersianDigits("سطح $avalancheLvl (${report.avalancheRisk}٪)"), report.avalancheRisk),
                            HazardDetailItem(WeatherMetricIcons.Sun, "فرابنفش", if (report.isNight) "شب (بدون تابش)" else PersianDateHelper.formatToPersianDigits("UV $uvStr (${report.uvRisk}٪)"), report.uvRisk)
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            hazardFactors.chunked(2).forEach { rowPair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowPair.forEach { factor ->
                                        val factorLevel = RiskPolicy.hazardIndex(factor.riskVal)
                                        val factorColor = RiskPalette.tint(factorLevel, isDark)
                                        Column(
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = factor.icon,
                                                        contentDescription = null,
                                                        tint = factorColor,
                                                        modifier = Modifier.size(10.dp)
                                                    )
                                                    Text(
                                                        text = factor.name,
                                                        fontSize = 8.5.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = scTextColor
                                                    )
                                                }
                                                Text(
                                                    text = factor.metricText,
                                                    fontSize = 8.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = factorColor
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(4.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(factorColor.copy(alpha = 0.15f))
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(fraction = (factor.riskVal / 100f).coerceIn(0f, 1f))
                                                        .height(4.dp)
                                                        .clip(RoundedCornerShape(2.dp))
                                                        .background(factorColor)
                                                )
                                            }
                                        }
                                    }
                                    if (rowPair.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                
                Text(
                    text = displayDescription,
                    fontSize = 12.5.sp,
                    lineHeight = 21.sp,
                    color = scTextColor,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                // Overall safety status badge (Visible to everyone)
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(glowColor.copy(alpha = if (isDark) 0.08f else 0.05f))
                        .border(1.dp, glowColor.copy(alpha = if (isDark) 0.25f else 0.35f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(RoundedCornerShape(100))
                                .background(glowColor)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when (effectiveRiskLevel) {
                                RiskLevel.SAFE -> "وضعیت کلی صعود: شرایط کاملاً ایمن و مناسب"
                                RiskLevel.CAUTION -> "وضعیت کلی صعود: نیازمند احتیاط کامل و تجهیزات فنی"
                                RiskLevel.DANGER -> "وضعیت کلی صعود: شرایط بحرانی صعود اکیداً ممنوع!"
                                null -> "وضعیت کلی صعود: نامشخص (داده ناقص)"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black,
                            color = glowColor
                        )
                    }
                }

                // 15-Minute Short-term Nowcasting Section (Under PRO/Premium subscription)
                if (isPremium) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (isDark) Color.White.copy(alpha = 0.02f) else Color.White.copy(alpha = 0.45f))
                            .border(1.dp, scCyanAccent.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                            .padding(14.dp)
                    ) {
                        if (!isCurrentSelected) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(scCyanAccent.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = WeatherMetricIcons.Nowcast,
                                        contentDescription = null,
                                        tint = scCyanAccent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Text(
                                    text = "پیش‌بینی فوق‌کوتاه‌مدت ۱۵ دقیقه‌ای",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Black,
                                    color = scCyanAccent
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "پایش فوق‌کوتاه‌مدت ۱۵ دقیقه‌ای رادار زنده مخصوص شرایط کنونی شماست. برای پایش مجدد زنده، روی کارت زمان فعلی (الان) کلیک کنید تا این پورتال فعال گردد.",
                                fontSize = 10.sp,
                                lineHeight = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = scTextColor
                            )
                        } else {
                            // Header Row with modern Live Tracking indicator
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(scCyanAccent.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = WeatherMetricIcons.Nowcast,
                                        contentDescription = null,
                                        tint = scCyanAccent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Text(
                                    text = "پیش‌بینی فوق‌کوتاه‌مدت ۱۵ دقیقه‌ای",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Black,
                                    color = scCyanAccent
                                )
                                Spacer(modifier = Modifier.weight(1f))
                                // Real-time active radar dot (Visible to Premium)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(RoundedCornerShape(100))
                                            .background(scCyanAccent)
                                    )
                                    Text(
                                        text = "پایش زنده فعال",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = scCyanAccent.copy(alpha = 0.8f)
                                    )
                                }
                            }
                        
                        Spacer(modifier = Modifier.height(12.dp))
                        
                        // High-fidelity Metrics Grid (3 equal-size, perfectly aligned cards)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Metric 1: Lightning & CAPE
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isDark) Color.White.copy(alpha = 0.02f) else Color.Black.copy(alpha = 0.03f))
                                    .border(1.dp, if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                                    .padding(horizontal = 6.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxHeight(),
                                    verticalArrangement = Arrangement.SpaceBetween,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = WeatherMetricIcons.Thunderstorm,
                                            contentDescription = null,
                                            tint = if (report.minutelyLightningTrend.contains("افزایش")) RiskPalette.tint(RiskLevel.DANGER, isDark) else scCyanAccent,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = "صاعقه و CAPE",
                                            fontSize = 9.sp,
                                            color = scSubTextColor,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = report.minutelyLightningTrend,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Black,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (report.minutelyLightningTrend.contains("افزایش")) RiskPalette.tint(RiskLevel.DANGER, isDark) else scTextColor
                                    )
                                }
                            }

                            // Metric 2: Precipitation Intensity
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isDark) Color.White.copy(alpha = 0.02f) else Color.Black.copy(alpha = 0.03f))
                                    .border(1.dp, if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                                    .padding(horizontal = 6.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxHeight(),
                                    verticalArrangement = Arrangement.SpaceBetween,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = minutelyPrecipIcon,
                                            contentDescription = null,
                                            tint = if (minutelyPrecipActive) scCyanAccent else scSubTextColor,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = "شدت بارش",
                                            fontSize = 9.sp,
                                            color = scSubTextColor,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = report.minutelyPrecipitationIntensity,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Black,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (minutelyPrecipActive) scCyanAccent else scTextColor
                                    )
                                }
                            }

                            // Metric 3: Instantaneous Peak Wind
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isDark) Color.White.copy(alpha = 0.02f) else Color.Black.copy(alpha = 0.03f))
                                    .border(1.dp, if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                                    .padding(horizontal = 6.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxHeight(),
                                    verticalArrangement = Arrangement.SpaceBetween,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = WeatherMetricIcons.Gust,
                                            contentDescription = null,
                                            tint = if (report.minutelyInstantaneousPeakWind.contains("تندباد")) RiskPalette.tint(RiskLevel.DANGER, isDark) else scSubTextColor,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = "تندباد لحظه‌ای",
                                            fontSize = 9.sp,
                                            color = scSubTextColor,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = report.minutelyInstantaneousPeakWind,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Black,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (report.minutelyInstantaneousPeakWind.contains("تندباد")) RiskPalette.tint(RiskLevel.DANGER, isDark) else scTextColor
                                    )
                                }
                            }
                        }
                        
                        Spacer(modifier = Modifier.height(10.dp))

                        // Model Confidence & Method Card (World-class UI/UX Banner)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(scCyanAccent.copy(alpha = if (isDark) 0.04f else 0.05f))
                                .border(1.dp, scCyanAccent.copy(alpha = if (isDark) 0.2f else 0.25f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Verified,
                                            contentDescription = null,
                                            tint = scCyanAccent,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "ضریب اطمینان مدل پیش‌بینی:",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = scTextColor
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = scCyanAccent.copy(alpha = 0.15f),
                                        border = BorderStroke(1.dp, scCyanAccent.copy(alpha = 0.4f))
                                    ) {
                                        Text(
                                            // برچسب کیفیت بر اساس درصد واقعی — نه هاردکد «عالی»
                                            text = "${PersianDateHelper.formatToPersianDigits(report.minutelyConfidencePercent)}٪" +
                                                when {
                                                    report.minutelyConfidencePercent >= 90 -> " (عالی)"
                                                    report.minutelyConfidencePercent >= 80 -> " (خوب)"
                                                    else -> " (تقریبی)"
                                                },
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = scCyanAccent,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                
                                LinearProgressIndicator(
                                    progress = { (report.minutelyConfidencePercent / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp)),
                                    color = scCyanAccent,
                                    trackColor = if (isDark) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.08f)
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = report.minutelyConfidenceLabel,
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = scSubTextColor
                                    )
                                    Text(
                                        text = "الگوریتم: ${report.minutelyInterpolationMethod}",
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = scCyanAccent.copy(alpha = if (isDark) 0.8f else 1f)
                                    )
                                }
                            }
                        }

                        // Explicit Interpolation Alert Badge for Non-Radar (e.g. Iran) regions
                        if (!MountaineeringHelper.isMinutely15NativeHighResolution(mountain.latitude, mountain.longitude)) {
                            val infoTone = RiskPalette.tone(RiskLevel.CAUTION, isDark)
                            Spacer(modifier = Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(infoTone.container)
                                    .border(1.dp, infoTone.border, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = "Interpolation Info",
                                        tint = infoTone.tint,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "داده‌های ۱۵ دقیقه‌ای این منطقه به دلیل عدم پوشش راداری مستقیم، با الگوریتم درون‌یابی Monotone Spline از مدل ساعتی Open-Meteo تولید شده‌اند.",
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = infoTone.tint,
                                        lineHeight = 13.sp
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        
                        // High-fidelity Immediate Risk Level Badge Row
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isDark) Color.White.copy(alpha = 0.01f) else Color.Black.copy(alpha = 0.02f))
                                .border(1.dp, if (isDark) Color.White.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = scSubTextColor,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "سطح ریسک لحظه‌ای (۱۵ دقیقه آینده):",
                                        fontSize = 10.sp,
                                        color = scSubTextColor,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                val immediateLevel = resolveImmediateRiskLevel(report.immediateRiskLevel)
                                val rColor = RiskPalette.tint(immediateLevel, isDark)
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = rColor.copy(alpha = 0.12f),
                                    border = BorderStroke(1.dp, rColor.copy(alpha = 0.35f))
                                ) {
                                    Text(
                                        text = report.immediateRiskLevel.ifBlank { "نامشخص" },
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black,
                                        color = rColor,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        // Dynamic immediate life-saving recommendation alert box
                        Spacer(modifier = Modifier.height(10.dp))
                        val minutelyRiskInfo = when (report.immediateRiskLevel.trim()) {
                            "بسیار بالا" -> Pair(
                                "هشدار جانی رعدوبرق و افت ناگهانی دما در ۱۵ دقیقه آینده! صعود را فوراً متوقف کرده و به سرعت به سمت جان‌پناه یا ترازهای ارتفاعی پایین‌تر فرار کنید.",
                                RiskPalette.tint(RiskLevel.DANGER, isDark)
                            )
                            "بالا" -> Pair(
                                "شرایط جوی به شدت ناپایدار است! احتمال رعدوبرق و رگبار شدید در ۱۵ دقیقه آینده بسیار بالا است. صعود را موقتاً تعلیق کرده و در پناهگاهی ایمن مستقر شوید.",
                                RiskPalette.tint(RiskLevel.DANGER, isDark)
                            )
                            "متوسط" -> Pair(
                                "ناپایداری‌های خفیف جوی گزارش شده است. هوشیار باشید، پوشش ضدآب خود را بپوشید و بر تحرکات ابرهای بالا دست نظارت دقیق داشته باشید.",
                                RiskPalette.tint(RiskLevel.CAUTION, isDark)
                            )
                            "عادی" -> Pair(
                                "شرایط جوی صعود برای ۱۵ دقیقه آینده کاملاً پایدار، مساعد و ایمن ارزیابی شده است. صعود خوشی داشته باشید!",
                                RiskPalette.tint(RiskLevel.SAFE, isDark)
                            )
                            else -> Pair(
                                "داده‌های کوتاه‌مدت ۱۵ دقیقه‌ای در دسترس نیست؛ سطح ریسک لحظه‌ای نامشخص است. پیش از ادامه، شرایط میدانی و هشدارهای جوی را بررسی کنید.",
                                RiskPalette.tint(null, isDark)
                            )
                        }
                        
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(minutelyRiskInfo.second.copy(alpha = if (isDark) 0.08f else 0.04f))
                                .border(1.dp, minutelyRiskInfo.second.copy(alpha = if (isDark) 0.35f else 0.45f), RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = minutelyRiskInfo.first,
                                fontSize = 9.5.sp,
                                lineHeight = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) Color.White else Color.Black.copy(alpha = 0.85f)
                            )
                        }

                        report.minutelySourceWarning?.let { warning ->
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = warning,
                                fontSize = 8.5.sp,
                                color = RiskPalette.tint(RiskLevel.CAUTION, isDark).copy(alpha = 0.9f),
                                fontWeight = FontWeight.Medium,
                                lineHeight = 12.sp
                            )
                        }
                    }
                }
            }

            if (redAlertItems.isNotEmpty() || yellowAlertItems.isNotEmpty() || (!isPremium && totalLockedAlertCount > 0)) {
                Spacer(modifier = Modifier.height(12.dp))
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (isDark) Color(0xFF1E2028) else Color(0xFFF8FAFC))
                            .border(1.dp, if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0), RoundedCornerShape(16.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.NotificationImportant,
                                contentDescription = "Alerts Summary",
                                tint = if (redAlertItems.isNotEmpty()) RiskPalette.tint(RiskLevel.DANGER, isDark) else RiskPalette.tint(RiskLevel.CAUTION, isDark),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isPremium) "بازه‌های مخاطره‌آمیز ۲۴ ساعت آینده:" else "بازه‌های مخاطره‌آمیز ۶ ساعت آینده:",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = scTextColor
                            )
                        }
                        if (redAlertItems.isEmpty() && yellowAlertItems.isEmpty()) {
                            val safeTone = RiskPalette.tone(RiskLevel.SAFE, isDark)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(safeTone.container)
                                    .border(1.dp, safeTone.border, RoundedCornerShape(12.dp))
                                    .padding(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Safe",
                                    tint = safeTone.tint,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "در این بازه زمانی، مخاطره خاصی برای صعود پیش‌بینی نشده و شرایط جوی نسبتاً پایدار است.",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = safeTone.tint,
                                    lineHeight = 16.sp
                                )
                            }
                        } else {
                            (redAlertItems + yellowAlertItems).forEach { alert ->
                                val maxR = alert.maxRiskIndex
                                val alertLevel = resolveHourlyAlertLevel(alert.status, maxR)
                                val alertTextColor = RiskPalette.tint(alertLevel, isDark)

                                val badgeBg = alertTextColor.copy(alpha = if (isDark) 0.12f else 0.08f)
                                val badgeBorder = alertTextColor.copy(alpha = if (isDark) 0.45f else 0.35f)

                                val pRiskStr = PersianDateHelper.formatToPersianDigits("${alert.maxRiskIndex}") + "٪"
                                val badgeLabel = when {
                                    maxR >= 75 -> "خطر حاد ($pRiskStr)"
                                    maxR >= 60 -> "خطر جانی ($pRiskStr)"
                                    maxR >= 45 -> "احتیاط بالا ($pRiskStr)"
                                    else -> "احتیاط ($pRiskStr)"
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(badgeBg)
                                        .border(1.dp, badgeBorder, RoundedCornerShape(12.dp))
                                        .padding(11.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        // Title Row & Severity Badge
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    imageVector = alert.primaryIcon,
                                                    contentDescription = "Hazard Icon",
                                                    tint = alertTextColor,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = alert.mainHazardName,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Black,
                                                    color = alertTextColor,
                                                    lineHeight = 17.sp,
                                                    maxLines = 1,
                                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(100),
                                                color = alertTextColor.copy(alpha = 0.15f),
                                                border = BorderStroke(0.8.dp, alertTextColor.copy(alpha = 0.4f))
                                            ) {
                                                Text(
                                                    text = badgeLabel,
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = alertTextColor,
                                                    maxLines = 1,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                )
                                            }
                                        }

                                        // Time Range Banner
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(alertTextColor.copy(alpha = if (isDark) 0.12f else 0.08f))
                                                .padding(horizontal = 8.dp, vertical = 5.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Schedule,
                                                    contentDescription = "Time Range Icon",
                                                    tint = alertTextColor,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                val timeStr = alert.timeRanges.joinToString(" • ")
                                                Text(
                                                    text = "بازه زمانی: $timeStr",
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = alertTextColor,
                                                    lineHeight = 15.sp,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }

                                        // Hazard Detail Badges (Explicit risk types and physical metrics - FlowRow for multi-line wrapping)
                                        if (alert.hazardItems.isNotEmpty()) {
                                            @OptIn(ExperimentalLayoutApi::class)
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                alert.hazardItems.forEach { hItem ->
                                                    Surface(
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = if (isDark) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.6f),
                                                        border = BorderStroke(0.6.dp, alertTextColor.copy(alpha = 0.35f))
                                                    ) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = hItem.icon,
                                                                contentDescription = null,
                                                                tint = alertTextColor,
                                                                modifier = Modifier.size(12.dp)
                                                            )
                                                            Text(
                                                                text = "${hItem.name} • ${hItem.metricText}",
                                                                fontSize = 9.5.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = scTextColor
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        // Multi-Hazard Synergy Banner
                                        if (alert.isMultiHazardSynergy) {
                                            val synergyTone = RiskPalette.tone(RiskLevel.CAUTION, isDark)
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(synergyTone.container)
                                                    .border(0.8.dp, synergyTone.border, RoundedCornerShape(8.dp))
                                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.Top,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Info,
                                                        contentDescription = null,
                                                        tint = synergyTone.tint,
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                    Text(
                                                        text = "اثر هم‌افزایی مخاطرات: ترکیب هم‌زمان چند عامل خطر (باد، سرما، رطوبت/دید) خطر هیپوترمی و سقوط را مضاعف می‌کند.",
                                                        fontSize = 9.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = synergyTone.tint,
                                                        lineHeight = 14.5.sp,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                            }
                                        }

                                        // Safety Action Instruction
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isDark) Color.White.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.03f),
                                            border = BorderStroke(0.6.dp, alertTextColor.copy(alpha = 0.25f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.Top,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.padding(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Info,
                                                    contentDescription = null,
                                                    tint = alertTextColor,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Text(
                                                    text = alert.actionRecommendation,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = scTextColor,
                                                    lineHeight = 15.sp,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    
                    if (!isPremium && totalLockedAlertCount > 0) {
                        val goldColor = scPremiumGold
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(goldColor.copy(alpha = if (isDark) 0.12f else 0.08f))
                                .border(1.dp, goldColor.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .clickable { viewModel.triggerBilling(true) }
                                .padding(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = "Pro Feature",
                                    tint = goldColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    val pCount = PersianDateHelper.formatToPersianDigits(totalLockedAlertCount)
                                    Text(
                                        text = "$pCount بازه مخاطره‌آمیز دیگر در ساعات ۷ تا ۲۴ آینده شناسایی شد!",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Black,
                                        color = goldColor
                                    )
                                    Text(
                                        text = "برای بازکردن رادار کامل ۲۴ ساعته مخاطرات و پروتکل‌های بقا کلیک کنید.",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = scTextColor,
                                        lineHeight = 14.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }



                if (isPremium) {

                    Spacer(modifier = Modifier.height(10.dp))

                    // ✅ نمایشگر پیوسته بقا و فرار از طوفان (مکمل فاز ۲)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isDark) Color(0xFF0D1527).copy(alpha = 0.5f) else Color.White.copy(alpha = 0.45f))
                            .border(0.6.dp, if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "وضعیت پیشرفته بقا و استراتژی طوفان:",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = scCyanAccent
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // دمای مرطوب
                            val wbVal = report.wetBulb
                            val (wbLabel, wbColor) = when {
                                wbVal == null -> "نامشخص" to scTextColor.copy(alpha = 0.5f)
                                // دمای مرطوب زیر صفر = یخزدگی/ورگلاس — هشدار، نه رنگ خنثی
                                wbVal < 0.0 -> "خطر انجماد" to RiskPalette.tint(RiskLevel.CAUTION, isDark)
                                wbVal <= 15.0 -> "ایده‌آل صعود" to RiskPalette.tint(RiskLevel.SAFE, isDark)
                                wbVal <= 22.0 -> "مطبوع" to RiskPalette.tint(RiskLevel.SAFE, isDark)
                                wbVal <= 28.0 -> "استرس گرمایی" to RiskPalette.tint(RiskLevel.CAUTION, isDark)
                                else -> "خطر گرمازدگی" to RiskPalette.tint(RiskLevel.DANGER, isDark)
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isDark) Color.White.copy(alpha = 0.03f) else Color.Black.copy(alpha = 0.03f))
                                    .padding(6.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = WeatherMetricIcons.Temperature,
                                            contentDescription = null,
                                            tint = scTextColor.copy(alpha = 0.75f),
                                            modifier = Modifier.size(10.dp)
                                        )
                                        Spacer(modifier = Modifier.width(2.dp))
                                        Text(
                                            text = "دمای مرطوب",
                                            fontSize = 8.sp,
                                            color = scTextColor.copy(alpha = 0.75f),
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    val wbText = if (report.wetBulb != null) {
                                        val wbAbs = PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(report.wetBulb)))
                                        val wbSign = if (report.wetBulb < 0) "-" else ""
                                        "\u200E$wbSign$wbAbs°C"
                                    } else "نامشخص"
                                    Text(
                                        text = wbText,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Black,
                                        color = wbColor,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = wbLabel,
                                        fontSize = 7.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = wbColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            // هومیدکس / شاخص گرما
                            val hVal = report.humidex
                            val (hLabel, hColor) = when {
                                hVal == null -> "نامشخص" to scTextColor.copy(alpha = 0.5f)
                                hVal < 0.0 -> "سرد / هیپوترمی" to RiskPalette.tint(RiskLevel.CAUTION, isDark)
                                hVal <= 25.0 -> "مطبوع و ایمن" to RiskPalette.tint(RiskLevel.SAFE, isDark)
                                hVal <= 35.0 -> "گرمای خفیف" to RiskPalette.tint(RiskLevel.CAUTION, isDark)
                                else -> "خطر گرمازدگی" to RiskPalette.tint(RiskLevel.DANGER, isDark)
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isDark) Color.White.copy(alpha = 0.03f) else Color.Black.copy(alpha = 0.03f))
                                    .padding(6.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = WeatherMetricIcons.Temperature,
                                            contentDescription = null,
                                            tint = scTextColor.copy(alpha = 0.75f),
                                            modifier = Modifier.size(10.dp)
                                        )
                                        Spacer(modifier = Modifier.width(2.dp))
                                        Text(
                                            text = "شاخص گرما",
                                            fontSize = 8.sp,
                                            color = scTextColor.copy(alpha = 0.75f),
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    val hText = if (report.humidex != null) {
                                        val hAbs = PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(report.humidex)))
                                        val hSign = if (report.humidex < 0) "-" else ""
                                        "\u200E$hSign$hAbs°C"
                                    } else "نامشخص"
                                    Text(
                                        text = hText,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Black,
                                        color = hColor,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = hLabel,
                                        fontSize = 7.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = hColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            // زمان سرمازدگی
                            val fbMins = report.frostbiteTimeMinutes
                            val (fbText, fbSubText, fbColor) = when {
                                fbMins == null -> Triple("ایمن / نامحدود", "پوشش نرمال", RiskPalette.tint(RiskLevel.SAFE, isDark))
                                fbMins <= 5 -> Triple("${PersianDateHelper.formatToPersianDigits(fbMins)} دقیقه", "انجماد آنی", RiskPalette.tint(RiskLevel.DANGER, isDark))
                                fbMins <= 15 -> Triple("${PersianDateHelper.formatToPersianDigits(fbMins)} دقیقه", "انجماد سریع", RiskPalette.tint(RiskLevel.DANGER, isDark))
                                fbMins <= 30 -> Triple("${PersianDateHelper.formatToPersianDigits(fbMins)} دقیقه", "خطر انجماد", RiskPalette.tint(RiskLevel.CAUTION, isDark))
                                else -> Triple("${PersianDateHelper.formatToPersianDigits(fbMins)} دقیقه", "هشدار سوزباد", RiskPalette.tint(RiskLevel.CAUTION, isDark))
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isDark) Color.White.copy(alpha = 0.03f) else Color.Black.copy(alpha = 0.03f))
                                    .padding(6.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = WeatherMetricIcons.WindChill,
                                            contentDescription = null,
                                            tint = scTextColor.copy(alpha = 0.75f),
                                            modifier = Modifier.size(10.dp)
                                        )
                                        Spacer(modifier = Modifier.width(2.dp))
                                        Text(
                                            text = "زمان سرمازدگی",
                                            fontSize = 8.sp,
                                            color = scTextColor.copy(alpha = 0.75f),
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = fbText,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black,
                                        color = fbColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = fbSubText,
                                        fontSize = 7.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = fbColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // کادر استراتژی فرار از طوفان و پروتکل‌های تاکتیکی نجات جان
                        val escapeColor = when (report.escapeAction) {
                            "DESCEND_IMMEDIATELY", "HOLD_POSITION" -> RiskPalette.tint(RiskLevel.DANGER, isDark)
                            "CAUTION" -> RiskPalette.tint(RiskLevel.CAUTION, isDark)
                            "CONTINUE" -> RiskPalette.tint(RiskLevel.SAFE, isDark)
                            else -> RiskPalette.tint(null, isDark)
                        }

                        val actionTagText = when (report.escapeAction) {
                            "DESCEND_IMMEDIATELY" -> "فرود فوری و بی‌درنگ"
                            "HOLD_POSITION" -> "توقف و پناه‌گیری در موقعیت"
                            "CAUTION" -> "صعود مشروط با احتیاط"
                            "CONTINUE" -> "شرایط صعود مساعد و پایدار"
                            else -> "وضعیت اقدام تاکتیکی نامشخص"
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(escapeColor.copy(alpha = if (isDark) 0.12f else 0.08f))
                                .border(0.8.dp, escapeColor.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // ۱. سطر عنوان اصلی و بج وضعیت اقدام
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f, fill = false)
                                ) {
                                    Icon(
                                        imageVector = when (report.escapeAction) {
                                            "CONTINUE" -> Icons.Default.CheckCircle
                                            "CAUTION" -> Icons.Default.Warning
                                            "DESCEND_IMMEDIATELY", "HOLD_POSITION" -> Icons.Default.Dangerous
                                            else -> Icons.Default.Info
                                        },
                                        contentDescription = "Escape Action Icon",
                                        tint = escapeColor,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = actionTagText,
                                        fontSize = 11.sp,
                                        color = escapeColor,
                                        fontWeight = FontWeight.Black,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (report.escapeTargetElevation > 0) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(escapeColor.copy(alpha = 0.20f))
                                            .border(0.5.dp, escapeColor.copy(alpha = 0.40f), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        val badgeLabel = when (report.escapeAction) {
                                            "DESCEND_IMMEDIATELY" -> "تراز فرود"
                                            "HOLD_POSITION" -> "تراز پناه‌گیری"
                                            "CAUTION" -> "تراز احتیاط"
                                            "CONTINUE" -> "تراز صعود"
                                            else -> "تراز نامشخص"
                                        }
                                        Text(
                                            text = "$badgeLabel: ${PersianDateHelper.formatToPersianDigits(report.escapeTargetElevation.toInt())}م",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Black,
                                            color = escapeColor,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            // ۲. سطر بج‌های اختصاصی پنجره زمانی فرار، سرعت فرود و جبهه پناه‌گیری (هم‌اندازه با وزن ۱)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (report.escapeTimeToImpactMinutes != null) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9))
                                            .padding(horizontal = 6.dp, vertical = 5.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = "پنجره فرار",
                                                fontSize = 8.sp,
                                                color = scTextColor.copy(alpha = 0.75f),
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = "${PersianDateHelper.formatToPersianDigits(report.escapeTimeToImpactMinutes)} دقیقه",
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Black,
                                                color = escapeColor,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }

                                if (report.escapeRequiredDescentRateMh != null) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9))
                                            .padding(horizontal = 6.dp, vertical = 5.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = "سرعت فرود",
                                                fontSize = 8.sp,
                                                color = scTextColor.copy(alpha = 0.75f),
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = "${PersianDateHelper.formatToPersianDigits(report.escapeRequiredDescentRateMh)} متر/ساعت",
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Black,
                                                color = escapeColor,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }

                                if (report.escapeShelterDirectionText.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9))
                                            .padding(horizontal = 6.dp, vertical = 5.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = "پناه‌گاه پشت باد",
                                                fontSize = 8.sp,
                                                color = scTextColor.copy(alpha = 0.75f),
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = report.escapeShelterDirectionText,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Black,
                                                color = scCyanAccent,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            // ۳. عنوان سناریو و علت اصلی خطر (راست‌چین کامل)
                            Text(
                                text = report.escapeReason,
                                fontSize = 9.5.sp,
                                color = scTextColor,
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 14.sp,
                                textAlign = TextAlign.Right,
                                modifier = Modifier.fillMaxWidth()
                            )

                            // ۴. دستورالعمل‌های گام‌به‌گام تاکتیکی نجات جان (Tactical Steps)
                            if (report.escapeTacticalSteps.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "دستورالعمل‌های حیاتی تاکتیکی (${report.escapeScenarioTitle}):",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Black,
                                    color = escapeColor,
                                    textAlign = TextAlign.Right,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    report.escapeTacticalSteps.forEach { step ->
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(if (isDark) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.6f))
                                                .padding(horizontal = 8.dp, vertical = 5.dp)
                                        ) {
                                            Text(
                                                text = step,
                                                fontSize = 9.sp,
                                                color = scTextColor,
                                                fontWeight = FontWeight.Medium,
                                                lineHeight = 13.5.sp,
                                                textAlign = TextAlign.Right,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                // CompositionLocalProvider guarantees 100% RTL and Right-Alignment across all 3 Cards
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    // Render Active Environmental Hazards (If any detected for Pro Users)
                    if (isPremium && report.environmentalHazards.isNotEmpty()) {
                        val sectionLevel = RiskAggregation.worstOf(report.environmentalHazardLevels)
                            ?: RiskLevel.SAFE
                        val sectionAccentColor = RiskPalette.tint(sectionLevel, isDark)

                        Spacer(modifier = Modifier.height(18.dp))
                        HorizontalDivider(color = scDividerColor, thickness = 1.dp)
                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(RoundedCornerShape(100))
                                        .background(sectionAccentColor)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "ریسک‌های محیطی و بحران‌های تراز صعود:",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Black,
                                    color = sectionAccentColor.copy(alpha = 0.95f),
                                    textAlign = TextAlign.Right
                                )
                            }

                            // 🎯 نشانگر ضریب اطمینان مدلسازی محیطی (هم‌راستا با منبع داده)
                            val confidencePct = report.environmentalConfidencePercent
                            val confidenceLevel = when {
                                confidencePct >= 80 -> RiskLevel.SAFE
                                confidencePct >= 60 -> RiskLevel.CAUTION
                                else -> RiskLevel.DANGER
                            }
                            val confidenceTone = RiskPalette.tone(confidenceLevel, isDark)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(confidenceTone.container)
                                    .border(
                                        1.dp,
                                        confidenceTone.border,
                                        RoundedCornerShape(6.dp)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.5.dp)
                            ) {
                                Text(
                                    text = "اطمینان داده: ${PersianDateHelper.formatToPersianDigits(confidencePct)}٪",
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = confidenceTone.tint,
                                    textAlign = TextAlign.Right
                                )
                            }
                        }

                        Text(
                            text = report.environmentalConfidenceLabel,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Normal,
                            color = scSubTextColor,
                            textAlign = TextAlign.Right,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                        )

                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            report.environmentalHazards.forEachIndexed { index, hazard ->
                                val hazardLevel = report.environmentalHazardLevels.getOrNull(index)
                                    ?: RiskLevel.CAUTION
                                val isPositive = hazardLevel == RiskLevel.SAFE
                                val hazardTone = RiskPalette.tone(hazardLevel, isDark)
                                val boxBg = hazardTone.container
                                val boxBorder = hazardTone.border
                                val itemTint = hazardTone.tint

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(boxBg)
                                        .border(1.dp, boxBorder, RoundedCornerShape(12.dp))
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (isPositive) Icons.Default.CheckCircle else Icons.Default.Warning,
                                        contentDescription = "Hazard Alert",
                                        tint = itemTint,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = hazard,
                                        fontSize = 11.sp,
                                        color = scTextColor,
                                        fontWeight = FontWeight.Bold,
                                        lineHeight = 16.sp,
                                        textAlign = TextAlign.Right,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    // Render Meteorological Risk Evaluation Basics
                    if (isPremium && report.riskAssessmentBasics.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(18.dp))
                        HorizontalDivider(color = scDividerColor, thickness = 1.dp)
                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(RoundedCornerShape(100))
                                        .background(glowColor)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "مبانی ترازسنجی و سنسورهای سنجش ریسک:",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Black,
                                    color = glowColor.copy(alpha = 0.95f),
                                    textAlign = TextAlign.Right
                                )
                            }

                            // ⚖️ نشانگر کالیبراسیون و دقت بارومتریک
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(glowColor.copy(alpha = 0.12f))
                                    .border(1.dp, glowColor.copy(alpha = 0.25f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.5.dp)
                            ) {
                                Text(
                                    text = "کالیبره ICAO/QNH",
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = glowColor,
                                    textAlign = TextAlign.Right
                                )
                            }
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            report.riskAssessmentBasics.forEach { fact ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (isDark) Color.White.copy(alpha = 0.015f) else Color.White.copy(alpha = 0.45f))
                                        .border(0.6.dp, if (isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(RoundedCornerShape(100))
                                            .background(glowColor)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = fact,
                                        fontSize = 10.5.sp,
                                        color = scTextColor,
                                        fontWeight = FontWeight.Medium,
                                        lineHeight = 16.sp,
                                        textAlign = TextAlign.Right,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    // Render Actionable Climbing Recommendations & Protocols
                    if (isPremium && report.climbingRecommendations.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(18.dp))
                        HorizontalDivider(color = scDividerColor, thickness = 1.dp)
                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Start,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(RoundedCornerShape(100))
                                    .background(scCyanAccent)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "پروتوکل‌های تاکتیکی صعود و بقای فنی:",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Black,
                                color = scCyanAccent,
                                textAlign = TextAlign.Right
                            )
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isDark) Color(0xFF090E17).copy(alpha = 0.6f) else Color.White.copy(alpha = 0.55f))
                                .border(1.dp, scCyanAccent.copy(alpha = if (isDark) 0.15f else 0.28f), RoundedCornerShape(16.dp))
                                .padding(14.dp)
                        ) {
                            report.climbingRecommendations.forEachIndexed { index, recommendation ->
                                val recLevel = report.climbingRecommendationLevels.getOrNull(index)
                                    ?: RiskLevel.SAFE
                                val isCriticalEscape = recLevel == RiskLevel.DANGER
                                val isCautionAction = recLevel == RiskLevel.CAUTION

                                val itemIcon = if (recLevel == RiskLevel.SAFE) {
                                    Icons.Default.CheckCircle
                                } else {
                                    Icons.Default.Warning
                                }
                                val itemTint = RiskPalette.tint(recLevel, isDark)

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        imageVector = itemIcon,
                                        contentDescription = "Recommendation Check",
                                        tint = itemTint,
                                        modifier = Modifier
                                            .size(14.dp)
                                            .padding(top = 2.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = recommendation,
                                        fontSize = 11.sp,
                                        lineHeight = 18.sp,
                                        color = if (isCriticalEscape) itemTint else scTextColor,
                                        fontWeight = if (isCriticalEscape || isCautionAction) FontWeight.Bold else FontWeight.Medium,
                                        textAlign = TextAlign.Right,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }

                if (!isPremium) {
                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = scDividerColor, thickness = 1.dp)
                    Spacer(modifier = Modifier.height(16.dp))

                    val goldColor = scPremiumGold
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.triggerBilling(true) },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = goldColor.copy(alpha = if (isDark) 0.05f else 0.08f)
                        ),
                        border = BorderStroke(1.dp, goldColor.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "Locked Feature",
                                tint = goldColor,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "از ۶ ساعت تا ۲۴ ساعت — کوهستانِ کامل در برابر چشمان شما",
                                fontWeight = FontWeight.Black,
                                fontSize = 12.5.sp,
                                color = getTextColor(),
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "با اشتراک پرو، رادار ۲۴ ساعته ریسک صعود کاملاً روشن می‌شود: پایش زنده ۱۵ دقیقه‌ای، ۶ شاخص تخصصی (رعدوبرق، باد و تندباد، وایت‌اوت، سرمازدگی، بهمن و فرابنفش)، استراتژی طوفان و پروتکل فرار، و توصیه‌های دقیق بقا برای هر ساعت صعود شما.",
                                fontSize = 10.5.sp,
                                color = getTextColor(0.7f),
                                textAlign = TextAlign.Center,
                                lineHeight = 16.sp
                            )
                            Text(
                                text = "ارتقا به پرو — کل روز را ببینید، نه فقط ۶ ساعت",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Black,
                                color = goldColor,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }

                // Official Mountaineering Safety Disclaimer Banner
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isDark) Color(0xFF1E293B).copy(alpha = 0.7f) else Color(0xFFF1F5F9))
                        .border(1.dp, if (isDark) Color(0xFF334155) else Color(0xFFCBD5E1), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "Safety Disclaimer",
                            tint = if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "این اپلیکیشن ابزار کمکی تصمیم‌گیری است و جایگزین قضاوت حرفه‌ای سرپرست تیم کوهنوردی نمی‌شود. همیشه آخرین گزارش‌های محلی هواشناسی و شرایط میدانی را بررسی کنید.",
                            fontSize = 10.sp,
                            color = scSubTextColor,
                            lineHeight = 15.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Right,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
}

data class AtmosphereRiskLevels(
    val wind: RiskLevel?,
    val oxygen: RiskLevel?,
    val chill: RiskLevel?,
    val freezing: RiskLevel?,
    val uv: RiskLevel?,
    val humidity: RiskLevel?,
    val gust: RiskLevel?,
    val visibility: RiskLevel?,
    val spread: RiskLevel?,
    val cape: RiskLevel?,
    val snowfall: RiskLevel?
)

/**
 * Evaluates every [CurrentWeatherSection] gauge through the central [RiskPolicy]
 * so its tag and color can never drift from shared thresholds.
 * Any metric whose observation is missing stays `null` (neutral/unknown) rather
 * than being fabricated into a safe reading.
 */
internal fun resolveAtmosphereHumidityRisk(
    humidityPct: Double?,
    visibilityMeters: Double?,
    cloudCoverPct: Double?
): RiskLevel? {
    val validHumidity = humidityPct?.takeIf { it.isFinite() && it >= 0.0 && it <= 100.0 }
    if (validHumidity != null) {
        return RiskPolicy.humidity(
            relativeHumidityPct = validHumidity,
            visibilityMeters = visibilityMeters,
            cloudCoverPct = cloudCoverPct
        )
    }
    // Missing/corrupt humidity stays neutral unless visibility alone proves a whiteout.
    return RiskPolicy.humidity(
        relativeHumidityPct = null,
        visibilityMeters = visibilityMeters,
        cloudCoverPct = cloudCoverPct
    ).takeIf { it == RiskLevel.DANGER }
}

internal fun evaluateAtmosphereRisks(
    windSpeedKmh: Double?,
    windGustKmh: Double?,
    windChillC: Double?,
    oxygenPct: Int?,
    freezingLevelM: Int?,
    altitudeM: Int,
    uvIndex: Double?,
    isNight: Boolean?,
    humidityPct: Double?,
    visibilityMeters: Double?,
    cloudCoverPct: Double?,
    spreadC: Double?,
    airTempC: Double?,
    capeJKg: Double?,
    snowfallCm: Double?
): AtmosphereRiskLevels = AtmosphereRiskLevels(
    wind = RiskPolicy.windSpeedOrNull(windSpeedKmh, altitudeM),
    oxygen = RiskPolicy.oxygenOrNull(oxygenPct?.toDouble()),
    chill = RiskPolicy.coldApparentOrNull(windChillC),
    freezing = RiskPolicy.freezingLevel(freezingLevelM?.toDouble(), altitudeM),
    uv = RiskPolicy.uvOrNull(uvIndex, isNight = isNight == true),
    humidity = resolveAtmosphereHumidityRisk(humidityPct, visibilityMeters, cloudCoverPct),
    gust = RiskPolicy.windGustOrNull(windGustKmh, altitudeM),
    visibility = RiskPolicy.visibility(visibilityMeters, cloudCoverPct),
    spread = RiskPolicy.dewPointSpreadOrNull(spreadC, airTempC),
    cape = RiskPolicy.capeOrNull(capeJKg),
    snowfall = RiskPolicy.snowfallOrNull(snowfallCm, RiskPolicy.Period.HOURLY)
)

/**
 * Worst-condition risk for one point of the 12-hour pressure/storm chart.
 * Pressure drop is a 3-hour trend; wind is evaluated at the climb altitude.
 * Unknown inputs are ignored; returns `null` only when every input is unknown.
 */
internal fun evaluateStormPointRisk(
    stormProbabilityPct: Int?,
    pressureDrop3hHpa: Double?,
    gustsKmh: Double?,
    capeJKg: Double?,
    weatherCode: Int?,
    altitudeM: Int
): RiskLevel? = RiskAggregation.worstOf(
    MountaineeringHelper.sanitizeProbabilityPercentOrNull(stormProbabilityPct)
        ?.let { RiskPolicy.hazardIndex(it) },
    pressureDrop3hHpa?.takeIf { it.isFinite() && it >= -100.0 && it <= 100.0 }
        ?.let { RiskPolicy.pressureTrend3h(it) },
    RiskPolicy.windGustOrNull(gustsKmh, altitudeM),
    RiskPolicy.capeOrNull(capeJKg),
    RiskPolicy.thunderOrNull(weatherCode)
)

data class AtmosphereStats(
    val windSpeed80m: Double?,
    val windDirection80m: Double?,
    val humidity: Double?,
    val surfacePressure: Double?,
    val freezingLevel: Int?,
    val uvIndex: Double?,
    val windCategory: String,
    val oxygenRatio: Int?,
    val hypoxiaWarning: String,
    val uvStatus: String,
    val uvHint: String,
    val humidityWarning: String,
    val visibility: Double?,
    val cloudCover: Double?,
    val cloudCoverWarning: String,
    val isDay: Boolean?,
    val dewPoint: Double?,
    val dewPointWarning: String,
    val cape: Double?,
    val snowfall: Double?,
    val snowfallWarning: String,
    val spread: Double?,
    val spreadWarning: String,
    val risks: AtmosphereRiskLevels
)

internal fun buildAtmosphereStats(
    current: CurrentWeather,
    hourly: HourlyData?,
    daily: com.example.data.remote.DailyData?,
    altitude: Int,
    mountain: MountainEntity,
    units: com.example.data.remote.WeatherUnits? = null,
    apiUtcOffsetSeconds: Int? = null
): AtmosphereStats {
    val tempUnit = units?.temperature2m ?: "°C"
    val windUnit = units?.windSpeed10m ?: "km/h"
    val wind80Unit = units?.windSpeed80m ?: windUnit
    val gustUnit = units?.windGusts10m ?: windUnit
    val precipUnit = units?.precipitation ?: "mm"
    val snowUnit = units?.snowfall ?: "cm"
    val snowDepthUnit = units?.snowDepth ?: "m"

    val offsetHours = com.example.ui.util.AstronomicalCalculator.resolvePeakOffset(
        apiUtcOffsetSeconds = apiUtcOffsetSeconds,
        name = mountain.name,
        latitude = mountain.latitude,
        longitude = mountain.longitude
    )
    val hourlyIndex = MountaineeringHelper.findHourlyIndexForCurrent(current, hourly, offsetHours)

    val tempC = MountaineeringHelper.normalizeTemperatureOrNull(current.temperature2m, tempUnit)
    val wind10Kmh = MountaineeringHelper.normalizeWindSpeedOrNull(current.windSpeed10m, windUnit)
    val wind80Kmh = when {
        current.windSpeed80m != null ->
            MountaineeringHelper.normalizeWindSpeedOrNull(current.windSpeed80m, wind80Unit)
        wind10Kmh != null ->
            MountaineeringHelper.adjustWindWithAltitude(wind10Kmh, 10.0, 80.0)
                .takeIf { it.isFinite() && it >= 0.0 && it <= 350.0 }
        else -> null
    }
    val windDirection80m = if (current.windDirection80m != null) {
        // A present-but-corrupt explicit direction stays unknown; only an
        // absent 80m direction may fall back to the 10m observation.
        current.windDirection80m.takeIf { it.isFinite() }
    } else {
        current.windDirection10m?.takeIf { it.isFinite() }
    }

    val humidity = MountaineeringHelper.sanitizeHumidityOrNull(current.relativeHumidity2m)
    val rawIsDay = if (current.isDay != null) {
        current.isDay.takeIf { it == 0 || it == 1 }
    } else {
        hourly?.isDay?.getOrNull(hourlyIndex)
    }
    val isDay: Boolean? = when (rawIsDay) {
        1 -> true
        0 -> false
        else -> null
    }
    val isNight = isDay?.let { !it }
    val windChill = if (tempC != null && wind10Kmh != null) {
        MountaineeringHelper.calculateWindChill(
            temp = tempC,
            windSpeed = wind10Kmh,
            isNight = isNight == true
        )
    } else null

    // Leave pressure/oxygen unknown when neither the current observation nor the
    // active hourly slot carries pressure; never fabricate an ISA default.
    val hourlyTempRaw = hourly?.temperature2m?.getOrNull(hourlyIndex)
    val hourlyTempC = MountaineeringHelper.normalizeTemperatureOrNull(hourlyTempRaw, tempUnit)
    val mountainTempC = if (hourlyTempRaw != null) {
        hourlyTempC
    } else {
        tempC?.minus((mountain.altitude - altitude) * 0.0065)
    }
    fun validPressure(value: Double?): Double? = MountaineeringHelper.validPressureHpa(value)
    val validCurrentPressure = validPressure(current.surfacePressure)
    val validCurrentQnh = validPressure(current.pressureMsl)
    val hourlySurfacePressure = validPressure(hourly?.surfacePressure?.getOrNull(hourlyIndex))
    val hourlyQnh = validPressure(hourly?.pressureMsl?.getOrNull(hourlyIndex))
    val fallbackPressure = when {
        validCurrentPressure != null -> validCurrentPressure
        validCurrentQnh != null -> MountaineeringHelper.calculateBarometricPressure(
            basePressure = null,
            baseTemp = tempC ?: 0.0, // QNH branch is ISA-only and does not use baseTemp.
            baseAltitude = altitude.toDouble(),
            targetAltitude = altitude.toDouble(),
            targetTemp = tempC,
            qnh = validCurrentQnh
        )
        hourlySurfacePressure != null && mountainTempC != null ->
            MountaineeringHelper.calculateBarometricPressure(
                basePressure = hourlySurfacePressure,
                baseTemp = mountainTempC,
                baseAltitude = mountain.altitude.toDouble(),
                targetAltitude = altitude.toDouble(),
                targetTemp = tempC,
                qnh = hourlyQnh ?: 1013.25
            )
        hourlyQnh != null -> MountaineeringHelper.calculateBarometricPressure(
            basePressure = null,
            baseTemp = mountainTempC ?: 0.0, // QNH branch is ISA-only and does not use baseTemp.
            baseAltitude = mountain.altitude.toDouble(),
            targetAltitude = altitude.toDouble(),
            targetTemp = tempC,
            qnh = hourlyQnh
        )
        else -> null
    }
    val surfacePressure = fallbackPressure
    val oxRatio = surfacePressure?.let { ((it / 1013.25) * 100.0).toInt() }
    val oxygenLevel = oxRatio?.let { RiskPolicy.oxygen(it.toDouble()) }
    val hypoxiaWarn = when (oxygenLevel) {
        RiskLevel.DANGER -> "خطر HAPE/HACE"
        RiskLevel.CAUTION -> "ریسک هیپوکسی"
        RiskLevel.SAFE -> "اکسیژن اتمسفر پایدار"
        null -> "نامشخص"
    }

    val freezingLevel = if (current.freezingLevelHeight != null) {
        MountaineeringHelper.validFreezingLevelMeters(current.freezingLevelHeight)?.toInt()
    } else {
        MountaineeringHelper.validFreezingLevelMeters(hourly?.freezingLevelHeight?.getOrNull(hourlyIndex))
            ?.toInt()
    }

    val rawSnowfall = if (current.snowfall != null) {
        current.snowfall.takeIf { it.isFinite() }
    } else {
        hourly?.snowfall?.getOrNull(hourlyIndex)?.takeIf { it.isFinite() }
    }
    val snowfall = rawSnowfall?.let {
        MountaineeringHelper.normalizeSnowfallCmOrNull(it, snowUnit)
    }
    val rawPrecip = if (current.precipitation != null) {
        current.precipitation.takeIf { it.isFinite() }
    } else {
        hourly?.precipitation?.getOrNull(hourlyIndex)?.takeIf { it.isFinite() }
    }
    val precipMm = rawPrecip?.let {
        MountaineeringHelper.normalizePrecipitationOrNull(it, precipUnit)
    }
    val rawSnowDepth = if (current.snowDepth != null) {
        current.snowDepth.takeIf { it.isFinite() }
    } else {
        hourly?.snowDepth?.getOrNull(hourlyIndex)?.takeIf { it.isFinite() }
    }
    val snowDepthCm = rawSnowDepth?.let {
        MountaineeringHelper.normalizeSnowDepthCmOrNull(it, snowDepthUnit)
    }
    val wetBulbAtLevel = if (tempC != null && humidity != null) {
        MountaineeringHelper.wetBulbTemp(tempC, humidity)
    } else null
    val isSnowCoverPresent = (snowfall ?: 0.0) > 0.0 ||
        (snowDepthCm ?: 0.0) > 0.0 ||
        ((precipMm ?: 0.0) > 0.0 && wetBulbAtLevel != null && wetBulbAtLevel <= 0.5)

    // Unknown UV stays nullable instead of fabricating 0.0 / SAFE when neither
    // daily UV nor hourly radiation (nor a known night) is available.
    val uvIndex = MountaineeringHelper.calculateResolvedUvIndexOrNull(
        current = current,
        hourly = hourly,
        daily = daily,
        altitude = altitude,
        mountainAltitude = mountain.altitude,
        snowCover = isSnowCoverPresent,
        snowfallRate = snowfall,
        hourlyIndex = hourlyIndex,
        offsetHours = offsetHours
    )
    val uvLevel = RiskPolicy.uvOrNull(uvIndex, isNight = isNight == true)
    val uvStat = when {
        uvIndex == null -> "نامشخص"
        uvLevel == RiskLevel.DANGER -> "بسیار زیاد (خطر پوست)"
        uvLevel == RiskLevel.CAUTION -> "متوسط تا زیاد (عینک)"
        isNight == true -> "بدون پرتو (شب)"
        uvIndex <= 0.0 -> "بدون تابش مؤثر"
        else -> "کم و ایمن"
    }
    val uvHint = when {
        uvIndex == null -> "داده تابش فرابنفش در دسترس نیست"
        isNight == true -> "بدون تابش خورشیدی در شب"
        uvIndex <= 0.0 -> "بدون تابش خورشیدی مؤثر"
        isSnowCoverPresent -> "تشدید با بازتاب برف و ارتفاع"
        else -> "تعدیل‌شده برای ارتفاع تراز"
    }

    val visibility = if (current.visibility != null) {
        MountaineeringHelper.resolveVisibilityMeters(current.visibility)
    } else {
        MountaineeringHelper.resolveVisibilityMeters(
            primary = null,
            fallback = hourly?.visibility?.getOrNull(hourlyIndex)
        )
    }
    val cloudCover = if (current.cloudCover != null) {
        MountaineeringHelper.sanitizeCloudCover(current.cloudCover)
    } else {
        MountaineeringHelper.sanitizeCloudCover(hourly?.cloudCover?.getOrNull(hourlyIndex)?.toDouble())
    }
    val visibilityLevel = RiskPolicy.visibility(visibility, cloudCover)
    // Humidity risk stays unknown when the humidity observation itself is
    // missing, except when visibility already proves a whiteout danger.
    val humidityLevel = resolveAtmosphereHumidityRisk(humidity, visibility, cloudCover)
    val humWarn = when (humidityLevel) {
        RiskLevel.DANGER -> "کور شدن دید (وایت‌اوت)"
        RiskLevel.CAUTION -> "رطوبت بالا و اشباع ابر"
        RiskLevel.SAFE -> "جو نیمه‌اشباع و سبک"
        null -> "نامشخص"
    }

    val cape = if (current.cape != null) {
        MountaineeringHelper.sanitizeCapeOrNull(current.cape)
    } else {
        MountaineeringHelper.sanitizeCapeOrNull(hourly?.cape?.getOrNull(hourlyIndex))
    }

    val windGusts = when {
        current.windGusts10m != null ->
            MountaineeringHelper.normalizeWindSpeedOrNull(current.windGusts10m, gustUnit)
        wind10Kmh != null && wind10Kmh > 0.0 ->
            (wind10Kmh * MountaineeringHelper.calculateDynamicGustFactor(cape))
                .takeIf { it.isFinite() && it >= 0.0 && it <= 350.0 }
        else -> null
    }

    val cloudWarn = when {
        visibility == null && cloudCover == null -> "نامشخص"
        visibilityLevel == RiskLevel.DANGER -> "دید بحرانی (وایت‌اوت)"
        cloudCover == null -> "پوشش ابر نامشخص"
        cloudCover > 85.0 -> "آسمان تمام ابری"
        cloudCover > 65.0 -> if (visibilityLevel == RiskLevel.CAUTION && visibility != null && visibility <= 4000.0) {
            "ابر متراکم و دید محدود"
        } else {
            "ابرگرفتگی متراکم"
        }
        cloudCover > 40.0 -> if (visibilityLevel == RiskLevel.CAUTION && visibility != null && visibility <= 4000.0) {
            "نیمه ابری و دید محدود"
        } else {
            "نیمه ابری تا ابری"
        }
        visibilityLevel == RiskLevel.CAUTION -> "دید محدود (مه سبک)"
        else -> "آسمان کاملاً صاف"
    }

    val explicitDewPointC = current.dewPoint2m
        ?.let { MountaineeringHelper.normalizeTemperatureOrNull(it, tempUnit) }
    val dewPoint = if (current.dewPoint2m != null) {
        // A present-but-corrupt dew point stays unknown instead of being
        // replaced by a derived value.
        explicitDewPointC
    } else if (tempC != null && humidity != null) {
        MountaineeringHelper.calculateDewPoint(tempC, humidity)
    } else null
    val spread = if (tempC != null && dewPoint != null) tempC - dewPoint else null
    val spreadLevel = RiskPolicy.dewPointSpreadOrNull(spread, tempC)
    val dewPointWarn = when (spreadLevel) {
        RiskLevel.DANGER -> if (spread != null && spread < 1.0) "خطر مه اشباع شدید" else "خطر حاد شبنم یخ‌بند"
        RiskLevel.CAUTION -> "نزدیک اشباع (احتمال مه)"
        RiskLevel.SAFE -> "جو مطلوب و بدون تراکم"
        null -> "نامشخص"
    }

    val snowfallLevel = RiskPolicy.snowfallOrNull(snowfall, RiskPolicy.Period.HOURLY)
    val snowfallWarn = when (snowfallLevel) {
        RiskLevel.DANGER -> "بحران بهمن و کولاک"
        RiskLevel.CAUTION -> "انباشت سنگین برف تازه"
        RiskLevel.SAFE -> if (snowfall != null && snowfall > 0.0) "بارش خفیف بدون خطر تجمعی" else "بدون بارش برف تازه"
        null -> "نامشخص"
    }

    val spreadWarn = when (spreadLevel) {
        RiskLevel.DANGER -> if (spread != null && spread < 1.0) "مه و اشباع کامل سطحی" else "خطر شبنم یخ‌بند"
        RiskLevel.CAUTION -> "مه‌گیر / تراکم سریع"
        RiskLevel.SAFE -> if (spread != null && spread < 10.0) "رطوبت معتدل و پایدار" else "هوای خشک و دید باز"
        null -> "نامشخص"
    }

    val windCategory = when (RiskPolicy.windSpeedOrNull(wind80Kmh, altitude)) {
        RiskLevel.DANGER -> "تندباد بحرانی"
        RiskLevel.CAUTION -> "تندباد شدید"
        RiskLevel.SAFE -> "باد معتدل و ایمن"
        null -> "نامشخص"
    }

    val atmosphereRisks = evaluateAtmosphereRisks(
        windSpeedKmh = wind80Kmh,
        windGustKmh = windGusts,
        windChillC = windChill,
        oxygenPct = oxRatio,
        freezingLevelM = freezingLevel,
        altitudeM = altitude,
        uvIndex = uvIndex,
        isNight = isNight,
        humidityPct = humidity,
        visibilityMeters = visibility,
        cloudCoverPct = cloudCover,
        spreadC = spread,
        airTempC = tempC,
        capeJKg = cape,
        snowfallCm = snowfall
    )

    return AtmosphereStats(
        windSpeed80m = wind80Kmh,
        windDirection80m = windDirection80m,
        humidity = humidity,
        surfacePressure = surfacePressure,
        freezingLevel = freezingLevel,
        windCategory = windCategory,
        oxygenRatio = oxRatio,
        hypoxiaWarning = hypoxiaWarn,
        uvStatus = uvStat,
        uvHint = uvHint,
        uvIndex = uvIndex,
        humidityWarning = humWarn,
        visibility = visibility,
        cloudCover = cloudCover,
        cloudCoverWarning = cloudWarn,
        isDay = isDay,
        dewPoint = dewPoint,
        dewPointWarning = dewPointWarn,
        cape = cape,
        snowfall = snowfall,
        snowfallWarning = snowfallWarn,
        spread = spread,
        spreadWarning = spreadWarn,
        risks = atmosphereRisks
    )
}

@Composable
fun CurrentWeatherSection(
    current: com.example.data.remote.CurrentWeather,
    hourly: com.example.data.remote.HourlyData?,
    daily: com.example.data.remote.DailyData? = null,
    altitude: Int,
    mountain: MountainEntity,
    units: com.example.data.remote.WeatherUnits? = null,
    apiUtcOffsetSeconds: Int? = null
) {
    val stats = remember(current, hourly, daily, altitude, mountain, units, apiUtcOffsetSeconds) {
        buildAtmosphereStats(
            current = current,
            hourly = hourly,
            daily = daily,
            altitude = altitude,
            mountain = mountain,
            units = units,
            apiUtcOffsetSeconds = apiUtcOffsetSeconds
        )
    }

    val isDark = MaterialTheme.colorScheme.background.isDark
    val accent = getAccentColor()
    val visibilityValueText = remember(stats.visibility) {
        val visibilityMeters = stats.visibility
        when {
            visibilityMeters == null -> "نامشخص"
            visibilityMeters >= 1000.0 -> {
                val km = visibilityMeters / 1000.0
                val pattern = if (km % 1.0 == 0.0) "%.0f" else "%.1f"
                "${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, pattern, km))} کیلومتر"
            }
            else -> "${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.0f", visibilityMeters))} متر"
        }
    }
    val visibilityStatusText = when {
        stats.visibility == null -> if (stats.risks.visibility == RiskLevel.CAUTION) "ابر متراکم" else "نامشخص"
        stats.risks.visibility == RiskLevel.DANGER -> "بحرانی"
        stats.visibility <= 4000.0 -> "محدود"
        stats.risks.visibility == RiskLevel.CAUTION -> "ابر متراکم"
        else -> "باز"
    }
    val freezingStatusText = when (stats.risks.freezing) {
        RiskLevel.DANGER -> "خطر یخ"
        RiskLevel.CAUTION -> "نزدیک انجماد"
        RiskLevel.SAFE -> "ایمن"
        null -> "نامشخص"
    }
    val capeStatusText = when (stats.risks.cape) {
        RiskLevel.DANGER -> "خطر صاعقه"
        RiskLevel.CAUTION -> "ناپایدار"
        RiskLevel.SAFE -> "پایدار"
        null -> "نامشخص"
    }
    val cloudValueText = if (stats.cloudCover == null) {
        "نامشخص"
    } else {
        "${PersianDateHelper.formatToPersianDigits(stats.cloudCover.toInt())}٪"
    }
    val humidityValueText = stats.humidity?.let {
        "${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.0f", it))}٪"
    } ?: "نامشخص"
    val dewPointValueText = stats.dewPoint?.let { dewPoint ->
        val dewPointAbs = PersianDateHelper.formatToPersianDigits(
            String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(dewPoint))
        )
        val dewPointSign = if (dewPoint < 0) "−" else ""
        "\u200E$dewPointSign$dewPointAbs°C"
    } ?: "نامشخص"
    val spreadValueText = stats.spread?.let {
        "${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", it))}°C"
    } ?: "نامشخص"
    val snowfallValueText = stats.snowfall?.let { snowfall ->
        when {
            snowfall <= 0.0 -> "۰ سانتی‌متر"
            snowfall >= 0.1 -> {
                val snowfallPattern = if (snowfall >= 1.0 && snowfall % 1.0 == 0.0) "%.0f" else "%.1f"
                "${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, snowfallPattern, snowfall))} سانتی‌متر"
            }
            // Keep trace accumulations visibly non-zero instead of rounding to "۰.۰".
            snowfall >= 0.01 -> {
                val traceText = PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.2f", snowfall))
                "$traceText سانتی‌متر"
            }
            else -> {
                val traceText = PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.3f", snowfall))
                "$traceText سانتی‌متر"
            }
        }
    } ?: "نامشخص"
    val uvFormatted = stats.uvIndex?.let { uvIndex ->
        if (uvIndex <= 0.0) {
            "۰.۰ UVI"
        } else {
            "${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", uvIndex))} UVI"
        }
    } ?: "نامشخص"
    val windValueText = stats.windSpeed80m?.let {
        "${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.0f", it))} ک.م/س"
    } ?: "نامشخص"
    val windDirectionText = MountaineeringHelper.getWindDirectionPersian(stats.windDirection80m)
    val windSpeedHintText = "سرعت باد: $windValueText"
    val pressureValueText = stats.surfacePressure?.let {
        "${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.0f", it))} hPa"
    } ?: "نامشخص"
    val oxygenHintText = stats.oxygenRatio?.let {
        "اکسیژن معادل: ${PersianDateHelper.formatToPersianDigits(it)}٪"
    } ?: "اکسیژن معادل: نامشخص"
    val freezingValueText = stats.freezingLevel?.let {
        "${PersianDateHelper.formatToPersianDigits(it)} متر"
    } ?: "نامشخص"
    val capeValueText = stats.cape?.let {
        "${PersianDateHelper.formatToPersianDigits(it.toInt())} J/kg"
    } ?: "نامشخص"

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("current_weather_card"),
        shape = RoundedCornerShape(24.dp),
        border = getCardBorderStroke(accent),
        colors = CardDefaults.cardColors(
            containerColor = getCardBgColor(Color(0xFF10141D))
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
        ) {
            // Header: specialized atmospheric monitoring + day/night context
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(accent.copy(alpha = if (isDark) 0.12f else 0.10f))
                            .border(1.dp, accent.copy(alpha = if (isDark) 0.26f else 0.22f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = WeatherMetricIcons.Pressure,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "پایش تخصصی اتمسفر",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = getTextColor(0.95f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "تحلیل فشار، دید، انجماد و ناپایداری • تراز ${PersianDateHelper.formatToPersianDigits(altitude)} متر",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Medium,
                            color = getTextColor(0.5f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                AtmosphereDayNightBadge(isDay = stats.isDay)
            }

            Spacer(modifier = Modifier.height(14.dp))

            // At-a-glance risk triage: visibility, freezing level, convective instability
            Text(
                text = "شاخص‌های کلیدی جو",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Black,
                color = getTextColor(0.72f),
                modifier = Modifier.padding(start = 2.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AtmosphereRiskSummaryCard(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    icon = WeatherMetricIcons.Fog,
                    label = "دید افقی",
                    value = visibilityValueText,
                    status = visibilityStatusText,
                    level = stats.risks.visibility
                )
                AtmosphereRiskSummaryCard(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    icon = WeatherMetricIcons.Frost,
                    label = "تراز انجماد",
                    value = freezingValueText,
                    status = freezingStatusText,
                    level = stats.risks.freezing
                )
                AtmosphereRiskSummaryCard(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    icon = WeatherMetricIcons.Thunderstorm,
                    label = "ناپایداری (CAPE)",
                    value = capeValueText,
                    status = capeStatusText,
                    level = stats.risks.cape
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 12-hour pressure & storm trend
            PressureStormChart(
                hourly = hourly,
                altitude = altitude,
                mountain = mountain,
                current = current,
                apiUtcOffsetSeconds = apiUtcOffsetSeconds,
                units = units
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Detailed diagnostic gauges (deduplicated with the hero summary)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(14.dp)
                        .clip(RoundedCornerShape(100))
                        .background(accent)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "سنجشگرهای تفصیلی جو",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = getTextColor(0.9f)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AtmosphereGridTile(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        icon = WeatherMetricIcons.Cloud,
                        title = "پوشش ابر",
                        value = cloudValueText,
                        hint = "پوشش آسمان در تراز صعود",
                        tagText = stats.cloudCoverWarning,
                        tagLevel = stats.risks.visibility
                    )
                    AtmosphereGridTile(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        icon = WeatherMetricIcons.Humidity,
                        title = "رطوبت نسبی جو",
                        value = humidityValueText,
                        hint = "میزان بخار آب در تراز صعود",
                        tagText = stats.humidityWarning,
                        tagLevel = stats.risks.humidity
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AtmosphereGridTile(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        icon = WeatherMetricIcons.Temperature,
                        title = "نقطه شبنم تراز",
                        value = dewPointValueText,
                        hint = "دمای اشباع و شروع تراکم",
                        tagText = stats.dewPointWarning,
                        tagLevel = stats.risks.spread
                    )
                    AtmosphereGridTile(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        icon = WeatherMetricIcons.Fog,
                        title = "فاصله اشباع مه",
                        value = spreadValueText,
                        hint = "اختلاف دما با نقطه شبنم",
                        tagText = stats.spreadWarning,
                        tagLevel = stats.risks.spread
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AtmosphereGridTile(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        icon = WeatherMetricIcons.Snowfall,
                        title = "بارش برف تازه",
                        value = snowfallValueText,
                        hint = "بارش برف در ساعت جاری",
                        tagText = stats.snowfallWarning,
                        tagLevel = stats.risks.snowfall
                    )
                    AtmosphereGridTile(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        icon = WeatherMetricIcons.Uv,
                        title = "شاخص فرابنفش",
                        value = uvFormatted,
                        hint = stats.uvHint,
                        tagText = stats.uvStatus,
                        tagLevel = stats.risks.uv
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AtmosphereGridTile(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        icon = WeatherMetricIcons.WindDirection,
                        title = "باد خط‌الراس",
                        value = windDirectionText,
                        hint = windSpeedHintText,
                        tagText = stats.windCategory,
                        tagLevel = stats.risks.wind
                    )
                    AtmosphereGridTile(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        icon = WeatherMetricIcons.Pressure,
                        title = "فشار و اکسیژن",
                        value = pressureValueText,
                        hint = oxygenHintText,
                        tagText = stats.hypoxiaWarning,
                        tagLevel = stats.risks.oxygen
                    )
                }
            }
        }
    }
}

@Composable
private fun AtmosphereDayNightBadge(isDay: Boolean?) {
    val isDark = MaterialTheme.colorScheme.background.isDark
    val isDayText = when (isDay) {
        true -> "روز"
        false -> "شب"
        null -> "نامشخص"
    }
    val badgeColor = remember(isDay, isDark) {
        if (isDay == null) {
            RiskPalette.tint(null, isDark)
        } else {
            WeatherCodeHelper.getConditionAccentColor(
                code = 0,
                isDay = if (isDay) 1 else 0,
                isDark = isDark
            )
        }
    }
    val badgeIcon = when (isDay) {
        true -> WeatherMetricIcons.Sun
        false -> WeatherMetricIcons.Moon
        null -> WeatherMetricIcons.Cloud
    }
    Surface(
        shape = RoundedCornerShape(100),
        color = badgeColor.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.35f))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = badgeIcon,
                contentDescription = null,
                tint = badgeColor,
                modifier = Modifier.size(11.dp)
            )
            Text(
                text = isDayText,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = badgeColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun AtmosphereRiskSummaryCard(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    value: String,
    status: String,
    level: RiskLevel?
) {
    val isDark = MaterialTheme.colorScheme.background.isDark
    val tone = RiskPalette.tone(level, isDark)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(tone.container)
            .border(1.dp, tone.border, RoundedCornerShape(14.dp))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tone.tint,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = label,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = getTextColor(0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = value,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Black,
                color = getTextColor(0.95f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Surface(
            shape = RoundedCornerShape(100),
            color = tone.track
        ) {
            Text(
                text = status,
                fontSize = 8.sp,
                fontWeight = FontWeight.ExtraBold,
                color = tone.tint,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ============================================================
// 📈 نمودار ۱۲ ساعته روند تغییرات فشار هوا و احتمال طوفان (Recharts style)
// ============================================================

data class HourlyPressureStormPoint(
    val hourLabel: String,
    val fullTime: String,
    val pressure: Double?,
    val stormProbability: Int?,
    val cape: Double?,
    val windGusts: Double?,
    val precipProb: Int?,
    val weatherCode: Int?,
    val p3hDrop: Double?,
    val riskLevel: RiskLevel?
)

/**
 * Builds the 12-hour pressure/storm series in normalized metric units.
 *
 * `current` is expected to be already altitude-adjusted to [altitude] but still
 * encoded in the API response's source `units`; all temperature, wind, gust and
 * precipitation fields are normalized here before calculation. Missing values
 * stay `null` instead of being replaced by fixed ISA/QNH or humidity defaults.
 */
internal fun buildPressureStormPoints(
    hourly: HourlyData?,
    altitude: Int,
    mountain: MountainEntity,
    current: com.example.data.remote.CurrentWeather,
    units: com.example.data.remote.WeatherUnits? = null,
    apiUtcOffsetSeconds: Int? = null
): List<HourlyPressureStormPoint> {
    if (hourly == null) return emptyList()
    val offsetHours = com.example.ui.util.AstronomicalCalculator.resolvePeakOffset(
        apiUtcOffsetSeconds = apiUtcOffsetSeconds,
        name = mountain.name,
        latitude = mountain.latitude,
        longitude = mountain.longitude
    )
    val currentHourIdx = MountaineeringHelper.findHourlyIndexForCurrent(current, hourly, offsetHours)
    if (currentHourIdx < 0) return emptyList()

    val sourceElev = mountain.altitude.toDouble()
    val targetElev = altitude.toDouble()
    val lapseOffset = (sourceElev - targetElev) * 0.0065
    val diffAlt = mountain.altitude - altitude
    val tempUnit = units?.temperature2m ?: "°C"
    val windUnit = units?.windSpeed10m ?: "km/h"
    val gustUnit = units?.windGusts10m ?: windUnit
    val precipUnit = units?.precipitation ?: "mm"

    fun validPressure(value: Double?): Double? = MountaineeringHelper.validPressureHpa(value)

    fun adjustedPressure(
        basePressure: Double?,
        qnh: Double?,
        baseTempC: Double?,
        targetTempC: Double?
    ): Double? = when {
        basePressure != null && baseTempC != null -> MountaineeringHelper.calculateBarometricPressure(
            basePressure = basePressure,
            baseTemp = baseTempC,
            baseAltitude = sourceElev,
            targetAltitude = targetElev,
            targetTemp = targetTempC,
            qnh = qnh ?: 1013.25
        )
        qnh != null -> MountaineeringHelper.calculateBarometricPressure(
            basePressure = null,
            baseTemp = baseTempC ?: 0.0, // QNH branch is ISA-only and does not use baseTemp.
            baseAltitude = sourceElev,
            targetAltitude = targetElev,
            targetTemp = targetTempC,
            qnh = qnh
        )
        else -> null
    }

    val currentTempC: Double? = MountaineeringHelper.normalizeTemperatureOrNull(
        current.temperature2m,
        tempUnit
    )
    val currentWind10Kmh: Double? = MountaineeringHelper.normalizeWindSpeedOrNull(
        current.windSpeed10m,
        windUnit
    )
    val currentGustKmh = current.windGusts10m?.let {
        MountaineeringHelper.normalizeWindSpeedOrNull(it, gustUnit)
    }
    val currentQnh = validPressure(current.pressureMsl)
    val currentQnhPressure = if (currentQnh != null) {
        MountaineeringHelper.calculateBarometricPressure(
            basePressure = null,
            baseTemp = currentTempC ?: 0.0, // QNH branch is ISA-only and does not use baseTemp.
            baseAltitude = targetElev,
            targetAltitude = targetElev,
            targetTemp = currentTempC,
            qnh = currentQnh
        )
    } else null

    val list = mutableListOf<HourlyPressureStormPoint>()
    val total = hourly.time.size
    for (step in 0 until 12) {
        val idx = currentHourIdx + step
        if (idx >= total) break
        val rawTime = hourly.time.getOrNull(idx) ?: ""
        val parsedHour = rawTime.substringAfter("T", "").substringBefore(":")
            .toIntOrNull()?.takeIf { it in 0..23 }
        val hourOnly = if (parsedHour != null) {
            PersianDateHelper.formatToPersianDigits(
                String.format(java.util.Locale.US, "%02d:00", parsedHour)
            )
        } else {
            "نامشخص"
        }
        val fullTime = rawTime.ifBlank { "نامشخص" }

        val hourlyTempRaw = hourly.temperature2m.getOrNull(idx)
        val hourlyTempC = hourlyTempRaw
            ?.let { MountaineeringHelper.normalizeTemperatureOrNull(it, tempUnit) }
        // `current` is already adjusted to the selected altitude; derive the
        // summit reference temperature only when the hourly observation is
        // absent (present-but-corrupt hourly data stays unknown).
        val rawTemp: Double? = if (hourlyTempRaw != null) {
            hourlyTempC
        } else {
            currentTempC?.minus(lapseOffset)
        }
        val adjTemp: Double? = if (step == 0) currentTempC else rawTemp?.plus(lapseOffset)

        val baseP = validPressure(hourly.surfacePressure?.getOrNull(idx))
        val qnhP = validPressure(hourly.pressureMsl?.getOrNull(idx))
        val hourlyAdjP = adjustedPressure(baseP, qnhP, rawTemp, adjTemp)
        // Step 0 mirrors the already altitude-adjusted current observation
        // shown by the pressure/oxygen tile and the hero card.
        val adjP = if (step == 0) {
            validPressure(current.surfacePressure) ?: currentQnhPressure ?: hourlyAdjP
        } else {
            hourlyAdjP
        }

        // CAPE: for step 0 (current hour) prefer the live current observation,
        // falling back to the active hourly slot; future hours use hourly cells.
        val capeFromHourly = MountaineeringHelper.sanitizeCapeOrNull(
            hourly.cape?.getOrNull(idx)
        )
        val capeVal = if (step == 0) {
            if (current.cape != null) {
                MountaineeringHelper.sanitizeCapeOrNull(current.cape)
            } else {
                capeFromHourly
            }
        } else {
            capeFromHourly
        }

        val hourlyPrecipNorm = hourly.precipitation?.getOrNull(idx)
            ?.let { MountaineeringHelper.normalizePrecipitationOrNull(it, precipUnit) }
        val precipMm = if (step == 0) {
            if (current.precipitation != null) {
                MountaineeringHelper.normalizePrecipitationOrNull(current.precipitation, precipUnit)
            } else {
                hourlyPrecipNorm
            }
        } else {
            hourlyPrecipNorm
        }
        val precipProb = MountaineeringHelper.sanitizeProbabilityPercentOrNull(
            hourly.precipitationProbability?.getOrNull(idx)
        )

        val hourlyCloud = MountaineeringHelper.sanitizeCloudCover(hourly.cloudCover?.getOrNull(idx))
        val cloudCoverVal = if (step == 0) {
            if (current.cloudCover != null) {
                MountaineeringHelper.sanitizeCloudCover(current.cloudCover)
            } else {
                hourlyCloud
            }
        } else {
            hourlyCloud
        }

        val hourlyFreezing = MountaineeringHelper.validFreezingLevelMeters(
            hourly.freezingLevelHeight?.getOrNull(idx)
        )
        val freezingLevelVal = if (step == 0) {
            if (current.freezingLevelHeight != null) {
                MountaineeringHelper.validFreezingLevelMeters(current.freezingLevelHeight)
            } else {
                hourlyFreezing
            }
        } else {
            hourlyFreezing
        }

        val rawCode = if (step == 0) {
            WeatherCodeHelper.normalizeWeatherCode(current.weatherCode)
        } else {
            hourly.weatherCode.getOrNull(idx)?.let { WeatherCodeHelper.normalizeWeatherCode(it) }
        }
        val code: Int? = rawCode?.takeIf { it != WeatherCodeHelper.UNKNOWN_CODE }?.let { validCode ->
            when {
                step == 0 -> validCode
                rawTemp == null || adjTemp == null -> validCode
                else -> {
                    val rawHumidity = MountaineeringHelper.sanitizeHumidityOrNull(
                        hourly.relativeHumidity2m?.getOrNull(idx)
                    )
                    val basePressureAtMountain = baseP ?: qnhP?.let {
                        MountaineeringHelper.calculateBarometricPressure(
                            basePressure = null,
                            baseTemp = rawTemp,
                            baseAltitude = sourceElev,
                            targetAltitude = sourceElev,
                            targetTemp = rawTemp,
                            qnh = it
                        )
                    }
                    val humidityAtAltitude = if (
                        rawHumidity != null && basePressureAtMountain != null && adjP != null
                    ) {
                        MountaineeringHelper.adjustHumidityWithAltitude(
                            baseHumidity = rawHumidity,
                            baseTemp = rawTemp,
                            basePressure = basePressureAtMountain,
                            targetTemp = adjTemp,
                            targetPressure = adjP
                        )
                    } else {
                        rawHumidity
                    }
                    MountaineeringHelper.adjustWeatherCodeForPhase(
                        weatherCode = validCode,
                        tempC = adjTemp,
                        humidityPct = humidityAtAltitude
                    )
                }
            }
        }

        // Wind/gust model mirrors the hero card: power-law altitude scaling
        // with a worst-case floor, and step 0 uses the current observation
        // directly because the caller already adjusted it to the target altitude.
        val gustFactor = MountaineeringHelper.calculateDynamicGustFactor(capeVal)
        val gusts: Double? = if (step == 0) {
            if (current.windGusts10m != null) {
                currentGustKmh
            } else {
                currentWind10Kmh?.takeIf { it > 0.0 }?.times(gustFactor)
                    ?.takeIf { it.isFinite() && it >= 0.0 && it <= 350.0 }
            }
        } else {
            val hourlyWind10 = hourly.windSpeed10m?.getOrNull(idx)
                ?.let { MountaineeringHelper.normalizeWindSpeedOrNull(it, windUnit) }
            val adjustedWind10 = hourlyWind10?.let {
                MountaineeringHelper.adjustWindForAltitudeLayer(
                    referenceWind = it,
                    fromAltitudeM = sourceElev,
                    toAltitudeM = targetElev,
                    referenceHeightM = 10.0
                )
            }?.takeIf { it.isFinite() && it >= 0.0 && it <= 350.0 }
            val rawHourlyGust = hourly.windGusts10m?.getOrNull(idx)
            if (rawHourlyGust != null) {
                MountaineeringHelper.normalizeWindSpeedOrNull(rawHourlyGust, gustUnit)?.let {
                    MountaineeringHelper.adjustWindForAltitudeLayer(
                        referenceWind = it,
                        fromAltitudeM = sourceElev,
                        toAltitudeM = targetElev,
                        referenceHeightM = 10.0
                    )
                }?.takeIf { it.isFinite() && it >= 0.0 && it <= 350.0 }
            } else {
                adjustedWind10?.takeIf { it > 0.0 }?.times(gustFactor)
                    ?.takeIf { it.isFinite() && it >= 0.0 && it <= 350.0 }
            }
        }

        // Calculate 3-hour pressure drop (p3hDrop) using actual hourly index.
        // A shorter/zero-length lookback cannot establish a 3-hour trend.
        val p3Idx = (idx - 3).coerceAtLeast(0)
        val timeDiff = idx - p3Idx
        val p3HourlyTempRaw = hourly.temperature2m.getOrNull(p3Idx)
        val p3HourlyTempC = p3HourlyTempRaw
            ?.let { MountaineeringHelper.normalizeTemperatureOrNull(it, tempUnit) }
        // A present-but-corrupt 3h hourly temperature stays unknown; only an
        // absent hourly observation may fall back to the current-derived value.
        val p3Temp = if (p3HourlyTempRaw != null) {
            p3HourlyTempC
        } else {
            currentTempC?.minus(diffAlt * 0.0065)
        }
        val p3BaseP = validPressure(hourly.surfacePressure?.getOrNull(p3Idx))
        val p3QnhP = validPressure(hourly.pressureMsl?.getOrNull(p3Idx))
        val p3AdjP = adjustedPressure(
            basePressure = p3BaseP,
            qnh = p3QnhP,
            baseTempC = p3Temp,
            targetTempC = p3Temp?.plus(diffAlt * 0.0065)
        )
        val actualP3hDrop: Double? = when {
            adjP == null || p3AdjP == null || timeDiff < 3 -> null
            else -> (p3AdjP - adjP) * (3.0 / timeDiff)
        }
        val pointP3hDrop = actualP3hDrop?.coerceAtLeast(0.0)

        // Standardized mountaineering lightning/storm risk engine. Unknown
        // convective inputs stay unknown instead of fabricating a 0/SAFE value.
        val hasLightningInputs = capeVal != null || precipMm != null ||
            cloudCoverVal != null || code != null
        val baseLightningRisk = if (!hasLightningInputs) {
            null
        } else {
            MountaineeringHelper.calculateLightningRisk(
                cape = capeVal,
                precipitation = precipMm,
                cloudCover = cloudCoverVal,
                freezingLevel = freezingLevelVal,
                summitElevation = altitude.toDouble(),
                weatherCode = code,
                lightningPotential = null
            )
        }

        val pressureDropBonus = when {
            pointP3hDrop == null -> 0
            pointP3hDrop >= 3.0 -> 25
            pointP3hDrop >= 2.0 -> 15
            pointP3hDrop >= 1.0 -> 8
            else -> 0
        }

        val stormPct = baseLightningRisk?.let { (it + pressureDropBonus).coerceIn(0, 100) }

        val pointRiskLevel = evaluateStormPointRisk(
            stormProbabilityPct = stormPct,
            pressureDrop3hHpa = actualP3hDrop,
            gustsKmh = gusts,
            capeJKg = capeVal,
            weatherCode = code,
            altitudeM = altitude
        )
        val finalRiskScore = when {
            stormPct != null && pointRiskLevel != null ->
                maxOf(stormPct, RiskAggregation.floorScore(pointRiskLevel)).coerceIn(0, 100)
            stormPct != null -> stormPct
            pointRiskLevel != null -> RiskAggregation.floorScore(pointRiskLevel)
            else -> null
        }

        list.add(
            HourlyPressureStormPoint(
                hourLabel = hourOnly,
                fullTime = fullTime,
                pressure = adjP,
                stormProbability = finalRiskScore,
                cape = capeVal,
                windGusts = gusts,
                precipProb = precipProb,
                weatherCode = code,
                p3hDrop = actualP3hDrop,
                riskLevel = pointRiskLevel
            )
        )
    }
    return list
}

/**
 * Resolves the 12-hour pressure trend from the available chart points.
 * Fewer than two pressure readings cannot establish a trend and stay unknown
 * instead of producing a fabricated SAFE zero-delta trend.
 */
internal fun resolvePressureTrendRisk(
    points: List<HourlyPressureStormPoint>
): Pair<Double?, RiskLevel?> {
    val readings = points.mapNotNull { it.pressure }
    if (readings.size < 2) return null to null
    val deltaP = readings.last() - readings.first()
    return deltaP to RiskPolicy.pressureTrend12h(-deltaP)
}

@Composable
fun PressureStormChart(
    hourly: HourlyData?,
    altitude: Int,
    mountain: MountainEntity,
    current: com.example.data.remote.CurrentWeather,
    apiUtcOffsetSeconds: Int? = null,
    units: com.example.data.remote.WeatherUnits? = null,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val vazirmatnTypeface = remember(context) {
        try {
            androidx.core.content.res.ResourcesCompat.getFont(context, com.example.R.font.vazirmatn_regular)
        } catch (e: Exception) {
            android.graphics.Typeface.DEFAULT
        }
    }

    val isDark = MaterialTheme.colorScheme.background.isDark
    val points = remember(hourly, altitude, mountain, current, units, apiUtcOffsetSeconds) {
        buildPressureStormPoints(
            hourly = hourly,
            altitude = altitude,
            mountain = mountain,
            current = current,
            units = units,
            apiUtcOffsetSeconds = apiUtcOffsetSeconds
        )
    }

    if (points.isEmpty()) return

    val (deltaP, trendRiskLevel) = resolvePressureTrendRisk(points)

    val pointsWorstLevel = RiskAggregation.worstOf(points.map { it.riskLevel })
    val overallRiskLevel = RiskAggregation.worstOf(
        pointsWorstLevel,
        trendRiskLevel
    )
    val alertTone = RiskPalette.tone(overallRiskLevel, isDark)
    val stormSeriesTone = RiskPalette.tone(RiskLevel.DANGER, isDark)
    val stormSeriesBaseTone = RiskPalette.tone(RiskLevel.CAUTION, isDark)
    val isSevereStormRisk = overallRiskLevel == RiskLevel.DANGER
    val isModerateStormRisk = overallRiskLevel == RiskLevel.CAUTION

    val alertMessage = when {
        overallRiskLevel == null -> "داده‌های کافی برای ارزیابی فشار و طوفان در ۱۲ ساعت آینده در دسترس نیست"
        trendRiskLevel == RiskLevel.DANGER -> "افت شدید فشار بارومتریک؛ احتمال ورود سیستم طوفان‌زا"
        isSevereStormRisk -> "احتمال بالا برای وقوع صاعقه و ناپایداری‌های طوفنده در ۱۲ ساعت آینده"
        isModerateStormRisk -> "ناپایداری احتمالی در ساعات آتی؛ احتیاط در صعود"
        deltaP != null && deltaP >= 2.0 -> "افزایش فشار بارومتریک؛ روند بهبود پایداری هوا"
        deltaP == null -> "روند فشار در دسترس نیست؛ شاخص‌های موجود طوفان و باد پایدار است"
        else -> "روند فشار جوی و پایداری هوا در ۱۲ ساعت آینده متعادل"
    }

    val alertColor = alertTone.tint

    val headerBadgeText = when (overallRiskLevel) {
        RiskLevel.DANGER -> "هشدار طوفان (۱۲س)"
        RiskLevel.CAUTION -> "احتیاط صعود (۱۲س)"
        RiskLevel.SAFE -> "جو پایدار (۱۲س)"
        null -> "داده ناکافی"
    }

    var selectedIndex by remember(points) { mutableIntStateOf(0) }
    val safeSelectedIndex = selectedIndex.coerceIn(0, points.lastIndex)
    val selectedPoint = points.getOrNull(safeSelectedIndex) ?: points.first()
    val pressureColor = getAccentColor()
    val chartSurfaceColor = getCardBgColor(Color(0xFF090D16))
    val tooltipSurfaceColor = getCardBgColor(Color(0xFF101726))
    val innerCardColor = MaterialTheme.colorScheme.surfaceVariant

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("pressure_storm_chart"),
        shape = RoundedCornerShape(18.dp),
        color = chartSurfaceColor,
        border = BorderStroke(1.dp, pressureColor.copy(alpha = if (isDark) 0.22f else 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            // Header: title + overall 12h risk badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = WeatherMetricIcons.RapidChange,
                        contentDescription = null,
                        tint = pressureColor,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "نمودار ۱۲ ساعته فشار و طوفان",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = getTextColor(1f),
                        fontFamily = Vazirmatn,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(100),
                    color = alertTone.container,
                    border = BorderStroke(1.dp, alertTone.border)
                ) {
                    Text(
                        text = headerBadgeText,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        color = alertColor,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        fontFamily = Vazirmatn,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Spacer(modifier = Modifier.height(7.dp))

            Text(
                text = alertMessage,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Medium,
                color = alertColor,
                lineHeight = 15.sp,
                fontFamily = Vazirmatn
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Legends row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Legend order follows the axes in RTL: storm (%) sits above the
                // right-hand axis and pressure (hPa) above the left-hand axis.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp, 8.dp)
                            .background(stormSeriesTone.tint.copy(alpha = 0.5f), RoundedCornerShape(2.dp))
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "احتمال طوفان (٪)",
                        fontSize = 9.sp,
                        color = getTextColor(0.8f),
                        fontFamily = Vazirmatn
                    )
                }

                Spacer(modifier = Modifier.width(16.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp, 3.dp)
                            .background(pressureColor, RoundedCornerShape(100))
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "فشار بارومتریک (hPa)",
                        fontSize = 9.sp,
                        color = getTextColor(0.8f),
                        fontFamily = Vazirmatn
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Canvas Chart
            val stormAreaTopColor = stormSeriesTone.tint.copy(alpha = 0.35f)
            val stormAreaBottomColor = stormSeriesBaseTone.tint.copy(alpha = 0.05f)
            val gridLineColor = getTextColor(0.12f)
            val textColor = getTextColor(0.6f)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .pointerInput(points) {
                        detectTapGestures { offset ->
                            val width = size.width
                            val leftPadding = 35.dp.toPx()
                            val rightPadding = 35.dp.toPx()
                            val availableWidth = width - leftPadding - rightPadding
                            val stepWidth = availableWidth / (points.size - 1).coerceAtLeast(1)
                            val rawIndex = ((offset.x - leftPadding) / stepWidth).roundToInt()
                            selectedIndex = rawIndex.coerceIn(0, points.size - 1)
                        }
                    }
                    .pointerInput(points) {
                        detectHorizontalDragGestures { change, _ ->
                            val width = size.width
                            val leftPadding = 35.dp.toPx()
                            val rightPadding = 35.dp.toPx()
                            val availableWidth = width - leftPadding - rightPadding
                            val stepWidth = availableWidth / (points.size - 1).coerceAtLeast(1)
                            val rawIndex = ((change.position.x - leftPadding) / stepWidth).roundToInt()
                            selectedIndex = rawIndex.coerceIn(0, points.size - 1)
                            change.consume()
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val width = size.width
                    val height = size.height
                    val leftPadding = 35.dp.toPx()
                    val rightPadding = 35.dp.toPx()
                    val topPadding = 16.dp.toPx()
                    val bottomPadding = 24.dp.toPx()

                    val chartWidth = width - leftPadding - rightPadding
                    val chartHeight = height - topPadding - bottomPadding

                    val pressureValues = points.mapNotNull { it.pressure }
                    val hasPressure = pressureValues.isNotEmpty()
                    val minP = if (hasPressure) pressureValues.minOf { it } - 1.2 else 0.0
                    val maxP = if (hasPressure) pressureValues.maxOf { it } + 1.2 else 1.0
                    val pRange = (maxP - minP).coerceAtLeast(1.0)

                    // Draw Horizontal Grid Lines & Y-Axis values
                    val gridSteps = 3
                    for (g in 0..gridSteps) {
                        val fraction = g / gridSteps.toFloat()
                        val y = topPadding + chartHeight * (1 - fraction)

                        drawLine(
                            color = gridLineColor,
                            start = Offset(leftPadding, y),
                            end = Offset(width - rightPadding, y),
                            strokeWidth = 1.dp.toPx()
                        )

                        // Left Y-Axis: Pressure (hPa)
                        val pText = if (hasPressure) {
                            val pVal = minP + pRange * fraction
                            PersianDateHelper.formatToPersianDigits(
                                String.format(java.util.Locale.US, "%.0f", pVal)
                            )
                        } else {
                            "—"
                        }
                        drawContext.canvas.nativeCanvas.drawText(
                            pText,
                            leftPadding - 6.dp.toPx(),
                            y + 4.dp.toPx(),
                            android.graphics.Paint().apply {
                                color = textColor.toArgb()
                                textSize = 8.sp.toPx()
                                textAlign = android.graphics.Paint.Align.RIGHT
                                typeface = vazirmatnTypeface
                            }
                        )

                        // Right Y-Axis: Storm Probability (%)
                        val stormVal = (fraction * 100).toInt()
                        val stormText = "${PersianDateHelper.formatToPersianDigits(stormVal)}٪"
                        drawContext.canvas.nativeCanvas.drawText(
                            stormText,
                            width - rightPadding + 6.dp.toPx(),
                            y + 4.dp.toPx(),
                            android.graphics.Paint().apply {
                                color = textColor.toArgb()
                                textSize = 8.sp.toPx()
                                textAlign = android.graphics.Paint.Align.LEFT
                                typeface = vazirmatnTypeface
                            }
                        )
                    }

                    val stepX = chartWidth / (points.size - 1).coerceAtLeast(1)

                    // 1. Render Storm Probability Area (Right Axis: 0..100).
                    // Unknown points split the curve instead of plotting a fake zero.
                    val stormSegments = mutableListOf<MutableList<Offset>>()
                    var currentStormSegment: MutableList<Offset>? = null
                    for (i in points.indices) {
                        val stormProbability = points[i].stormProbability
                        if (stormProbability == null) {
                            currentStormSegment = null
                            continue
                        }
                        val x = leftPadding + i * stepX
                        val stormFrac = stormProbability / 100f
                        val y = topPadding + chartHeight * (1 - stormFrac)
                        if (currentStormSegment == null) {
                            currentStormSegment = mutableListOf()
                            stormSegments.add(currentStormSegment)
                        }
                        currentStormSegment.add(Offset(x, y))
                    }
                    for (segment in stormSegments) {
                        if (segment.isEmpty()) continue
                        val stormPath = Path()
                        val stormFillPath = Path()
                        val first = segment.first()
                        stormPath.moveTo(first.x, first.y)
                        stormFillPath.moveTo(first.x, topPadding + chartHeight)
                        stormFillPath.lineTo(first.x, first.y)
                        for (s in 1 until segment.size) {
                            val prev = segment[s - 1]
                            val curr = segment[s]
                            val controlX1 = prev.x + (curr.x - prev.x) / 2f
                            val controlX2 = prev.x + (curr.x - prev.x) / 2f
                            stormPath.cubicTo(controlX1, prev.y, controlX2, curr.y, curr.x, curr.y)
                            stormFillPath.cubicTo(controlX1, prev.y, controlX2, curr.y, curr.x, curr.y)
                        }
                        val last = segment.last()
                        stormFillPath.lineTo(last.x, topPadding + chartHeight)
                        stormFillPath.close()

                        drawPath(
                            path = stormFillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(stormAreaTopColor, stormAreaBottomColor),
                                startY = topPadding,
                                endY = topPadding + chartHeight
                            )
                        )
                        drawPath(
                            path = stormPath,
                            color = stormSeriesTone.tint.copy(alpha = 0.7f),
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                    }

                    // 2. Render Pressure Line (Left Axis: minP..maxP)
                    val pressurePath = Path()
                    val pointOffsets = MutableList<Offset?>(points.size) { null }
                    var previousPressurePos: Offset? = null

                    for (i in points.indices) {
                        val pressure = points[i].pressure
                        if (pressure == null) {
                            previousPressurePos = null
                            continue
                        }
                        val x = leftPadding + i * stepX
                        val pFrac = ((pressure - minP) / pRange).toFloat()
                        val y = topPadding + chartHeight * (1 - pFrac)
                        val pos = Offset(x, y)
                        pointOffsets[i] = pos

                        val prev = previousPressurePos
                        if (prev == null) {
                            pressurePath.moveTo(x, y)
                        } else {
                            val controlX1 = prev.x + (x - prev.x) / 2f
                            val controlX2 = prev.x + (x - prev.x) / 2f
                            pressurePath.cubicTo(controlX1, prev.y, controlX2, y, x, y)
                        }
                        previousPressurePos = pos
                    }

                    if (hasPressure) {
                        drawPath(
                            path = pressurePath,
                            color = pressureColor,
                            style = Stroke(width = 2.5.dp.toPx())
                        )
                    }

                    // 3. Draw Circles & Highlights
                    for (i in points.indices) {
                        val pos = pointOffsets[i]
                        val isSelected = i == safeSelectedIndex
                        val x = leftPadding + i * stepX

                        // Time label under X-axis
                        val hourStr = points[i].hourLabel
                        if (i % 2 == 0 || isSelected) {
                            drawContext.canvas.nativeCanvas.drawText(
                                hourStr,
                                x,
                                height - 4.dp.toPx(),
                                android.graphics.Paint().apply {
                                    color = (if (isSelected) pressureColor else textColor).toArgb()
                                    textSize = 8.5.sp.toPx()
                                    textAlign = android.graphics.Paint.Align.CENTER
                                    typeface = vazirmatnTypeface
                                    if (isSelected) isFakeBoldText = true
                                }
                            )
                        }

                        if (pos != null) {
                            if (isSelected) {
                                // Vertical guide line for selected hour
                                drawLine(
                                    color = pressureColor.copy(alpha = 0.5f),
                                    start = Offset(pos.x, topPadding),
                                    end = Offset(pos.x, topPadding + chartHeight),
                                    strokeWidth = 1.5.dp.toPx()
                                )

                                // Halo circle
                                drawCircle(
                                    color = pressureColor.copy(alpha = 0.3f),
                                    radius = 7.dp.toPx(),
                                    center = pos
                                )
                                drawCircle(
                                    color = pressureColor,
                                    radius = 4.dp.toPx(),
                                    center = pos
                                )
                            } else {
                                drawCircle(
                                    color = pressureColor,
                                    radius = 2.5.dp.toPx(),
                                    center = pos
                                )
                            }
                        } else if (isSelected) {
                            // Selected hour has no pressure reading; still mark the hour.
                            drawLine(
                                color = pressureColor.copy(alpha = 0.25f),
                                start = Offset(x, topPadding),
                                end = Offset(x, topPadding + chartHeight),
                                strokeWidth = 1.dp.toPx()
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Selected Hour Detail Tooltip Box (2x2 Grid + Advisory)
            val formatP = selectedPoint.pressure?.let {
                String.format(java.util.Locale.US, "%.1f", it)
            }

            val p3hDrop = selectedPoint.p3hDrop
            val p3hTrendStr = when {
                p3hDrop == null -> "نامشخص"
                p3hDrop > 0.1 -> "کاهش ${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", p3hDrop))} hPa"
                p3hDrop < -0.1 -> "افزایش ${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", -p3hDrop))} hPa"
                else -> "بدون تغییر"
            }

            val selectedLevel = selectedPoint.riskLevel
            val selectedTone = RiskPalette.tone(selectedLevel, isDark)

            val stormRiskBadgeText = when (selectedLevel) {
                RiskLevel.DANGER -> "خطر طوفان"
                RiskLevel.CAUTION -> "احتیاط صعود"
                RiskLevel.SAFE -> "شرایط پایدار"
                null -> "داده ناکافی"
            }
            val stormRiskBadgeColor = selectedTone.tint

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = tooltipSurfaceColor,
                border = BorderStroke(1.dp, selectedTone.border)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                ) {
                    // Header (Time & Storm Status)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = pressureColor.copy(alpha = 0.15f)
                            ) {
                                Text(
                                    text = "ساعت ${selectedPoint.hourLabel}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = pressureColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    fontFamily = Vazirmatn,
                                    maxLines = 1
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "وضعیت جوی",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = getTextColor(0.7f),
                                fontFamily = Vazirmatn,
                                maxLines = 1
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(100),
                            color = selectedTone.container,
                            border = BorderStroke(1.dp, selectedTone.border)
                        ) {
                            Text(
                                text = stormRiskBadgeText,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = stormRiskBadgeColor,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                fontFamily = Vazirmatn,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // 2x2 Grid Layout with IntrinsicSize.Max for identical cell heights
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Card 1: Pressure
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(10.dp),
                            color = innerCardColor,
                            border = BorderStroke(1.dp, getTextColor(0.08f))
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "فشار بارومتریک",
                                    fontSize = 9.sp,
                                    color = getTextColor(0.6f),
                                    fontFamily = Vazirmatn,
                                    maxLines = 1
                                )
                                Text(
                                    text = formatP?.let {
                                        "${PersianDateHelper.formatToPersianDigits(it)} hPa"
                                    } ?: "نامشخص",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = pressureColor,
                                    fontFamily = Vazirmatn,
                                    maxLines = 1
                                )
                                Text(
                                    text = "روند ۳ساعته: $p3hTrendStr",
                                    fontSize = 8.5.sp,
                                    color = getTextColor(0.75f),
                                    fontFamily = Vazirmatn,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Card 2: Storm & Rain
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(10.dp),
                            color = innerCardColor,
                            border = BorderStroke(1.dp, getTextColor(0.08f))
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "طوفان و بارش",
                                    fontSize = 9.sp,
                                    color = getTextColor(0.6f),
                                    fontFamily = Vazirmatn,
                                    maxLines = 1
                                )
                                Text(
                                    text = selectedPoint.stormProbability?.let {
                                        "${PersianDateHelper.formatToPersianDigits(it)}٪ طوفان"
                                    } ?: "نامشخص",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = stormRiskBadgeColor,
                                    fontFamily = Vazirmatn,
                                    maxLines = 1
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = selectedPoint.weatherCode?.takeIf { it in 0..99 }?.let {
                                            WeatherCodeHelper.getPrecipitationTypeIcon(it)
                                        } ?: WeatherMetricIcons.Cloud,
                                        contentDescription = null,
                                        tint = getTextColor(0.75f),
                                        modifier = Modifier.size(10.dp)
                                    )
                                    Text(
                                        text = selectedPoint.precipProb?.let {
                                            "احتمال بارش: ${PersianDateHelper.formatToPersianDigits(it)}٪"
                                        } ?: "احتمال بارش: نامشخص",
                                        fontSize = 8.5.sp,
                                        color = getTextColor(0.75f),
                                        fontFamily = Vazirmatn,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Card 3: Wind Gusts
                        val gustsKmh = selectedPoint.windGusts
                        val gustsVal = gustsKmh?.roundToInt()
                        val gustsLevel = gustsKmh?.let { RiskPolicy.windGust(it, altitude) }
                        val gustsColor = RiskPalette.tint(gustsLevel, isDark)
                        val gustsStatusStr = when (gustsLevel) {
                            RiskLevel.DANGER -> "طوفانی و خطرناک"
                            RiskLevel.CAUTION -> "تندباد شدید"
                            RiskLevel.SAFE -> "سرعت عادی باد"
                            null -> "نامشخص"
                        }

                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(10.dp),
                            color = innerCardColor,
                            border = BorderStroke(1.dp, getTextColor(0.08f))
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "تندباد لحظه‌ای",
                                    fontSize = 9.sp,
                                    color = getTextColor(0.6f),
                                    fontFamily = Vazirmatn,
                                    maxLines = 1
                                )
                                Text(
                                    text = gustsVal?.let {
                                        "${PersianDateHelper.formatToPersianDigits(it)} ک.م/س"
                                    } ?: "نامشخص",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = gustsColor,
                                    fontFamily = Vazirmatn,
                                    maxLines = 1
                                )
                                Text(
                                    text = "وضعیت: $gustsStatusStr",
                                    fontSize = 8.5.sp,
                                    color = getTextColor(0.75f),
                                    fontFamily = Vazirmatn,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Card 4: CAPE Index
                        val capeVal = selectedPoint.cape?.toInt()
                        val capeLevel = selectedPoint.cape?.let { RiskPolicy.cape(it) }
                        val capeColor = RiskPalette.tint(capeLevel, isDark)
                        val capeStatusStr = when (capeLevel) {
                            RiskLevel.DANGER -> "ریسک بالا صاعقه"
                            RiskLevel.CAUTION -> "ناپایداری موضعی"
                            RiskLevel.SAFE -> "جو کاملاً پایدار"
                            null -> "نامشخص"
                        }

                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(10.dp),
                            color = innerCardColor,
                            border = BorderStroke(1.dp, getTextColor(0.08f))
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "شاخص ناپایداری CAPE",
                                    fontSize = 9.sp,
                                    color = getTextColor(0.6f),
                                    fontFamily = Vazirmatn,
                                    maxLines = 1
                                )
                                Text(
                                    text = capeVal?.let {
                                        "${PersianDateHelper.formatToPersianDigits(it)} J/kg"
                                    } ?: "نامشخص",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = capeColor,
                                    fontFamily = Vazirmatn,
                                    maxLines = 1
                                )
                                Text(
                                    text = "وضعیت: $capeStatusStr",
                                    fontSize = 8.5.sp,
                                    color = getTextColor(0.75f),
                                    fontFamily = Vazirmatn,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Mountaineering Safety Advisory Banner
                    Spacer(modifier = Modifier.height(10.dp))
                    val hourAdvisory = when (selectedLevel) {
                        RiskLevel.DANGER ->
                            "هشدار صعود: شرایط جوی این ساعت پرخطر است؛ احتمال تندباد شدید، ناپایداری و صاعقه وجود دارد. صعود به خط‌الرأس توصیه نمی‌شود."
                        RiskLevel.CAUTION ->
                            "احتیاط کوهنوردی: احتمال تندباد، ناپایداری یا پدیده‌های ناگهانی جوی وجود دارد. پناهگاه‌ها را مدنظر داشته باشید."
                        RiskLevel.SAFE ->
                            "شرایط مساعد کوهنوردی: فشار جو متعادل و ریسک طوفان در این ساعت پایین است."
                        null ->
                            "برای این ساعت داده‌های کافی فشار، طوفان یا باد ثبت نشده است؛ ارزیابی را با اطلاعات میدانی تکمیل کنید."
                    }

                    val advisoryBg = selectedTone.container
                    val advisoryTxtColor = selectedTone.tint

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = advisoryBg
                    ) {
                        Text(
                            text = hourAdvisory,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = advisoryTxtColor,
                            lineHeight = 14.sp,
                            fontFamily = Vazirmatn,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AtmosphereGridTile(
    icon: ImageVector,
    title: String,
    value: String,
    hint: String,
    tagText: String,
    tagLevel: RiskLevel?,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.isDark
    val tagTone = RiskPalette.tone(tagLevel, isDark)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 128.dp),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, tagTone.border),
        colors = CardDefaults.cardColors(
            containerColor = getCardBgColor(Color(0xFF0C101B))
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Status accent strip anchored to the reading edge
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(3.5.dp)
                    .background(tagTone.tint.copy(alpha = 0.9f))
                    .align(Alignment.CenterStart)
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 14.dp, end = 12.dp, top = 11.dp, bottom = 11.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(tagTone.track),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = tagTone.tint,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = title,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = getTextColor(0.58f),
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = value,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black,
                        color = getTextColor(0.96f),
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = hint,
                        fontSize = 9.sp,
                        color = getTextColor(0.44f),
                        lineHeight = 12.sp,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = RoundedCornerShape(100),
                    color = tagTone.container,
                    border = BorderStroke(1.dp, tagTone.border),
                    modifier = Modifier.align(Alignment.Start)
                ) {
                    Text(
                        text = tagText,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = tagTone.tint,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

data class DailySunStats(
    val sunrisePersian: String,
    val sunsetPersian: String,
    val totalDaylightPersian: String,
    val alpineStartPersian: String,
    val alpineEndPersian: String
)

data class MoonStats(
    val phaseName: String,
    val phaseSymbol: String,
    val illuminationPercent: Double,
    val moonrise: String,
    val moonset: String,
    val isInSky: Boolean,
    val stateText: String,
    val intensity: String,
    val intensityLevel: RiskLevel?,
    val isValid: Boolean = true,
    val ageDays: Double = 0.0,
    val effectiveIlluminationPercent: Double = 0.0,
    val currentAltitude: Double = 0.0
)

private fun unavailableMoonStats(): MoonStats = MoonStats(
    phaseName = "فاز ماه نامشخص",
    phaseSymbol = "—",
    illuminationPercent = Double.NaN,
    moonrise = "نامشخص",
    moonset = "نامشخص",
    isInSky = false,
    stateText = "داده نجومی ماه نامشخص است",
    intensity = "داده نجومی ماه نامشخص است",
    intensityLevel = null,
    isValid = false,
    ageDays = Double.NaN,
    effectiveIlluminationPercent = Double.NaN,
    currentAltitude = Double.NaN
)

data class DaylightReport(
    val status: String,
    val message: String,
    val riskLevel: RiskLevel?,
    val isDaylight: Boolean
)

data class AlpineWindowReport(
    val status: String,
    val message: String,
    val riskLevel: RiskLevel?,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val currentProgress: Float,
    val totalDurationText: String,
    val isInside: Boolean
)

@Composable
fun MoonPhaseCanvas(
    illuminationPercent: Int,
    ageDays: Double,
    phaseName: String = "",
    modifier: Modifier = Modifier
) {
    val isWaxing = if (ageDays > 0.0) {
        ageDays < 14.76
    } else {
        !phaseName.contains("کاهنده") && !phaseName.contains("آخر")
    }
    val illumination = (illuminationPercent / 100f).coerceIn(0f, 1f)
    com.example.ui.weather.MoonPhaseViewCompose(
        illumination = illumination,
        isWaxing = isWaxing,
        ageDays = ageDays,
        modifier = modifier
    )
}

private fun isHourInInterval(h: Double, start: Double, end: Double): Boolean {
    return if (start <= end) {
        h >= start && h < end
    } else {
        h >= start || h < end
    }
}

/**
 * Normalizes the current observation for the mountaineering/alpine dispatch.
 * `current` is altitude-adjusted but still encoded in the API response units,
 * so imperial payloads must be converted before comparing or displaying.
 */
internal data class AlpineHazardInputs(
    val tempC: Double?,
    val windSpeedKmh: Double?,
    val windGustKmh: Double?,
    val capeJkg: Double?,
    val isWindHazard: Boolean,
    val isColdHazard: Boolean,
    val isConvectiveHazard: Boolean,
    val isWeatherHazard: Boolean,
    val hasUnknownCriticalWeather: Boolean = false
)

internal fun resolveAlpineHazardInputs(
    current: com.example.data.remote.CurrentWeather,
    hourly: com.example.data.remote.HourlyData?,
    units: com.example.data.remote.WeatherUnits? = null,
    altitudeM: Int = 0
): AlpineHazardInputs {
    val tempUnit = units?.temperature2m ?: "°C"
    val windUnit = units?.windSpeed10m ?: "km/h"
    val gustUnit = units?.windGusts10m ?: windUnit

    val tempC = MountaineeringHelper.normalizeTemperatureOrNull(current.temperature2m, tempUnit)
    val windSpeedKmh = MountaineeringHelper.normalizeWindSpeedOrNull(current.windSpeed10m, windUnit)
    val windGustKmh = MountaineeringHelper.normalizeWindSpeedOrNull(current.windGusts10m, gustUnit)
    val weatherCode = WeatherCodeHelper.normalizeWeatherCode(current.weatherCode)

    val hourPrefix = current.time.takeIf { it.length >= 13 }?.take(13)
    val currentHourIdx = if (hourPrefix != null && hourly != null) {
        hourly.time.indexOfFirst { it.startsWith(hourPrefix) }
    } else -1
    val capeJkg = if (current.cape != null) {
        // Present-but-corrupt current CAPE stays unknown instead of being
        // masked by the matching hourly slot.
        MountaineeringHelper.sanitizeCapeOrNull(current.cape)
    } else {
        MountaineeringHelper.sanitizeCapeOrNull(hourly?.cape?.getOrNull(currentHourIdx))
    }

    // Shared altitude-aware wind/cold thresholds; convective instability at the
    // CAPE caution threshold or an explicit WMO thunderstorm code is treated as
    // a hazard inside the alpine golden window.
    val isWindHazard = RiskPolicy.windOrNull(
        speedKmh = windSpeedKmh,
        gustsKmh = windGustKmh,
        altitudeM = altitudeM
    ) == RiskLevel.DANGER
    val isColdHazard = RiskPolicy.coldAirOrNull(tempC) == RiskLevel.DANGER
    val isConvectiveHazard = RiskPolicy.thunderOrNull(weatherCode) == RiskLevel.DANGER ||
        (capeJkg != null && RiskPolicy.capeOrNull(capeJkg) != RiskLevel.SAFE)
    val isWeatherHazard = isWindHazard || isColdHazard || isConvectiveHazard
    // Missing/corrupt temperature, sustained wind, weather code or an explicit
    // corrupt gust means the safety of the alpine window cannot be certified.
    // A missing CAPE observation alone stays non-blocking (legacy contract).
    val hasUnknownCriticalWeather = tempC == null ||
        windSpeedKmh == null ||
        weatherCode == WeatherCodeHelper.UNKNOWN_CODE ||
        (current.windGusts10m != null && windGustKmh == null)
    return AlpineHazardInputs(
        tempC = tempC,
        windSpeedKmh = windSpeedKmh,
        windGustKmh = windGustKmh,
        capeJkg = capeJkg,
        isWindHazard = isWindHazard,
        isColdHazard = isColdHazard,
        isConvectiveHazard = isConvectiveHazard,
        isWeatherHazard = isWeatherHazard,
        hasUnknownCriticalWeather = hasUnknownCriticalWeather
    )
}

internal data class AlpineWindowGeometry(
    val startUTC: Double,
    val endUTC: Double,
    val durationHours: Double
)

/**
 * Computes the alpine golden window (start = sunrise - 2h, end = sunset - 4h).
 * Returns `null` when the day is too short for a positive-length window instead
 * of wrapping a negative interval into a bogus ~24h safe window.
 */
internal fun resolveAlpineWindowGeometry(
    riseUTC: Double?,
    setUTC: Double?
): AlpineWindowGeometry? {
    if (riseUTC == null || setUTC == null || !riseUTC.isFinite() || !setUTC.isFinite()) return null
    val daylightHours = ((setUTC - riseUTC) % 24.0 + 24.0) % 24.0
    val durationHours = daylightHours - 2.0
    if (durationHours <= 0.0) return null
    val startUTC = ((riseUTC - 2.0) % 24.0 + 24.0) % 24.0
    val endUTC = ((setUTC - 4.0) % 24.0 + 24.0) % 24.0
    return AlpineWindowGeometry(startUTC, endUTC, durationHours)
}

/** Rounds a duration to whole minutes, carrying 60 minutes into the next hour. */
internal fun splitRoundedHoursMinutes(durationHours: Double): Pair<Int, Int> {
    if (!durationHours.isFinite() || durationHours <= 0.0) return 0 to 0
    val totalMinutes = kotlin.math.round(durationHours * 60.0).toLong()
    return (totalMinutes / 60L).toInt() to (totalMinutes % 60L).toInt()
}

/**
 * Observation-based day/night fallback used when astronomical sun times are
 * unavailable. Missing/invalid `is_day` stays `null` instead of assuming a
 * fabricated 06:00–18:00 local window.
 */
internal fun resolveObservedIsDay(
    current: com.example.data.remote.CurrentWeather,
    hourly: com.example.data.remote.HourlyData?,
    offsetHours: Double
): Boolean? {
    current.isDay?.takeIf { it == 0 || it == 1 }?.let { return it == 1 }
    val idx = MountaineeringHelper.findHourlyIndexForCurrent(current, hourly, offsetHours)
    if (idx < 0) return null
    return hourly?.isDay?.getOrNull(idx)?.takeIf { it == 0 || it == 1 }?.let { it == 1 }
}

/**
 * Current daylight state with neutral unknown handling. When NOAA sun times
 * are usable they decide; polar day/night flags are explicit; otherwise only
 * an observed `is_day` value is trusted. Returns `null` when none is available.
 */
internal fun resolveCurrentDaylight(
    sunTimesUsable: Boolean,
    sunriseUTC: Double?,
    sunsetUTC: Double?,
    currentHourUTC: Double,
    isPolarDay: Boolean,
    isPolarNight: Boolean,
    observedIsDay: Boolean?
): Boolean? {
    if (sunTimesUsable) {
        if (sunriseUTC == null || sunsetUTC == null || !sunriseUTC.isFinite() ||
            !sunsetUTC.isFinite() || !currentHourUTC.isFinite()
        ) return null
        return if (sunriseUTC < sunsetUTC) {
            currentHourUTC >= sunriseUTC && currentHourUTC < sunsetUTC
        } else {
            currentHourUTC >= sunriseUTC || currentHourUTC < sunsetUTC
        }
    }
    return when {
        isPolarDay -> true
        isPolarNight -> false
        else -> observedIsDay
    }
}

@Composable
fun MountaineeringStatsSection(
    current: com.example.data.remote.CurrentWeather,
    altitude: Int,
    daily: com.example.data.remote.DailyData?,
    hourly: com.example.data.remote.HourlyData?,
    mountain: com.example.data.local.MountainEntity,
    units: com.example.data.remote.WeatherUnits? = null,
    apiUtcOffsetSeconds: Int? = null,
    minuteTick: Long = 0L
) {
    val isDark = MaterialTheme.colorScheme.background.isDark

    // Central astronomical calculations based on selected peak's coordinates, elevation and calculated peak local offset.
    // Prefer the DST-aware offset from the Open-Meteo API response; fall back to the standard-time estimate.
    val peakOffsetHours = com.example.ui.util.AstronomicalCalculator.resolvePeakOffset(
        apiUtcOffsetSeconds = apiUtcOffsetSeconds,
        name = mountain.name,
        latitude = mountain.latitude,
        longitude = mountain.longitude
    )
    
    // Shared minute clock (passed from HomeScreenContent) — replaces the
    // per-card timer; at most one re-evaluation per real minute.
    val statsTick = minuteTick

    val currentHourUTC = remember(statsTick) {
        val nowCal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
        nowCal.get(java.util.Calendar.HOUR_OF_DAY) + nowCal.get(java.util.Calendar.MINUTE) / 60.0
    }

    val statsPeakLocalTimeText = remember(mountain, currentHourUTC, apiUtcOffsetSeconds) {
        try {
            val peakOffset = com.example.ui.util.AstronomicalCalculator.resolvePeakOffset(
                apiUtcOffsetSeconds = apiUtcOffsetSeconds,
                name = mountain.name,
                latitude = mountain.latitude,
                longitude = mountain.longitude
            )
            val localHour = (currentHourUTC + peakOffset + 24.0) % 24.0
            if (peakOffset.isFinite() && localHour.isFinite()) {
                val formatted = com.example.ui.util.AstronomicalCalculator.formatFractionalHour(localHour)
                val persianTime = "\u200E" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(formatted)
                val offsetSign = if (peakOffset >= 0) "+" else ""
                val formattedOffset = String.format(java.util.Locale.US, "%.1f", peakOffset)
                val offsetPersian = "\u200E$offsetSign" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(formattedOffset)
                "ساعت محلی قله: $persianTime (UTC$offsetPersian)"
            } else {
                "ساعت محلی قله: نامشخص"
            }
        } catch (e: Exception) {
            "ساعت محلی قله: نامشخص"
        }
    }
    
    val mountainLocalCalendar = remember(peakOffsetHours, statsTick) {
        val offsetMillis = (peakOffsetHours * 3600 * 1000).toLong()
        val localTimeMillis = System.currentTimeMillis() + offsetMillis
        java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = localTimeMillis
        }
    }

    val todayNoonUTC = remember(mountainLocalCalendar) {
        try {
            val yr = mountainLocalCalendar.get(java.util.Calendar.YEAR)
            val mn = mountainLocalCalendar.get(java.util.Calendar.MONTH)
            val dy = mountainLocalCalendar.get(java.util.Calendar.DAY_OF_MONTH)
            
            val noonCal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
            noonCal.set(yr, mn, dy, 12, 0, 0)
            noonCal.set(java.util.Calendar.MILLISECOND, 0)
            noonCal.time
        } catch (e: Exception) {
            val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
            cal.set(java.util.Calendar.HOUR_OF_DAY, 12)
            cal.set(java.util.Calendar.MINUTE, 0)
            cal.set(java.util.Calendar.SECOND, 0)
            cal.set(java.util.Calendar.MILLISECOND, 0)
            cal.time
        }
    }

    val sunTimesUTC = remember(mountain, altitude, todayNoonUTC) {
        try {
            com.example.ui.util.AstronomicalCalculator.calculateSunriseSunsetUTC(
                latitude = mountain.latitude,
                longitude = mountain.longitude,
                elevation = altitude.toDouble(),
                date = todayNoonUTC
            )
        } catch (e: Exception) {
            null
        }
    }

    val twilightTimesUTC = remember(mountain, altitude, todayNoonUTC) {
        try {
            com.example.ui.util.AstronomicalCalculator.calculateTwilightTimesUTC(
                latitude = mountain.latitude,
                longitude = mountain.longitude,
                elevation = altitude.toDouble(),
                date = todayNoonUTC
            )
        } catch (e: Exception) {
            null
        }
    }

    val isPolarDay = sunTimesUTC?.isAlwaysAbove == true
    val isPolarNight = sunTimesUTC?.isAlwaysBelow == true
    val sunTimesUsable = sunTimesUTC != null &&
        !sunTimesUTC.isAlwaysBelow &&
        !sunTimesUTC.isAlwaysAbove &&
        sunTimesUTC.sunriseUTC?.isFinite() == true &&
        sunTimesUTC.sunsetUTC?.isFinite() == true

    val alpineGeometry = remember(sunTimesUTC, sunTimesUsable) {
        if (sunTimesUsable) {
            resolveAlpineWindowGeometry(sunTimesUTC?.sunriseUTC, sunTimesUTC?.sunsetUTC)
        } else null
    }
    val hasAlpineWindow = alpineGeometry != null

    val sunriseLocal: Double? = remember(sunTimesUTC, sunTimesUsable, peakOffsetHours) {
        if (sunTimesUsable) {
            sunTimesUTC?.sunriseUTC?.let { ((it + peakOffsetHours) % 24.0 + 24.0) % 24.0 }
        } else null
    }

    val sunsetLocal: Double? = remember(sunTimesUTC, sunTimesUsable, peakOffsetHours) {
        if (sunTimesUsable) {
            sunTimesUTC?.sunsetUTC?.let { ((it + peakOffsetHours) % 24.0 + 24.0) % 24.0 }
        } else null
    }

    val dawnLocal: Double? = remember(twilightTimesUTC, peakOffsetHours, sunriseLocal) {
        twilightTimesUTC?.nauticalDawnUTC?.takeIf { it.isFinite() }
            ?.let { ((it + peakOffsetHours) % 24.0 + 24.0) % 24.0 }
            ?: sunriseLocal?.let { (it - 0.8 + 24.0) % 24.0 }
    }
    val duskLocal: Double? = remember(twilightTimesUTC, peakOffsetHours, sunsetLocal) {
        twilightTimesUTC?.nauticalDuskUTC?.takeIf { it.isFinite() }
            ?.let { ((it + peakOffsetHours) % 24.0 + 24.0) % 24.0 }
            ?: sunsetLocal?.let { (it + 0.8) % 24.0 }
    }
    val dawnPersian = remember(dawnLocal, isPolarDay, isPolarNight, sunTimesUsable) {
        when {
            isPolarDay -> "روشن دائم"
            isPolarNight -> "تاریک دائم"
            !sunTimesUsable || dawnLocal == null -> "نامشخص"
            else -> "\u200E" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(
                com.example.ui.util.AstronomicalCalculator.formatFractionalHour(dawnLocal!!)
            )
        }
    }
    val duskPersian = remember(duskLocal, isPolarDay, isPolarNight, sunTimesUsable) {
        when {
            isPolarDay -> "روشن دائم"
            isPolarNight -> "تاریک دائم"
            !sunTimesUsable || duskLocal == null -> "نامشخص"
            else -> "\u200E" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(
                com.example.ui.util.AstronomicalCalculator.formatFractionalHour(duskLocal!!)
            )
        }
    }

    val alpineStartLocal: Double? = remember(sunriseLocal) {
        // همراستا با alpineReport: شروع پنجره = طلوع − ۲ ساعت
        sunriseLocal?.let { (it - 2.0 + 24.0) % 24.0 }
    }

    val alpineEndLocal: Double? = remember(sunsetLocal) {
        // همراستا با alpineReport: پایان پنجره = غروب − ۴ ساعت
        sunsetLocal?.let { (it - 4.0 + 24.0) % 24.0 }
    }

    val currentHourLocal = remember(currentHourUTC, peakOffsetHours) {
        ((currentHourUTC + peakOffsetHours + 24.0) % 24.0).toFloat()
    }
    
    val hasAstronomicalData = sunTimesUTC != null && (sunTimesUsable || isPolarDay || isPolarNight)
    val calculationPrecisionText = if (hasAstronomicalData) "دقیق (NOAA)" else "نامشخص (داده نجومی ناقص)"
    val calculationPrecisionLevel: RiskLevel? =
        if (hasAstronomicalData) RiskLevel.SAFE else null
    val calculationPrecisionColor = RiskPalette.tint(calculationPrecisionLevel, isDark)

    val observedIsDay = remember(current, hourly, peakOffsetHours) {
        resolveObservedIsDay(current, hourly, peakOffsetHours)
    }

    val isCurrentlyDaylight: Boolean? = remember(
        sunTimesUTC,
        sunTimesUsable,
        currentHourUTC,
        isPolarDay,
        isPolarNight,
        observedIsDay
    ) {
        resolveCurrentDaylight(
            sunTimesUsable = sunTimesUsable,
            sunriseUTC = sunTimesUTC?.sunriseUTC,
            sunsetUTC = sunTimesUTC?.sunsetUTC,
            currentHourUTC = currentHourUTC,
            isPolarDay = isPolarDay,
            isPolarNight = isPolarNight,
            observedIsDay = observedIsDay
        )
    }

    val sunStats = remember(sunTimesUTC, sunTimesUsable, peakOffsetHours) {
        if (sunTimesUsable && sunTimesUTC?.sunriseUTC != null && sunTimesUTC.sunsetUTC != null) {
            val riseUTC = sunTimesUTC.sunriseUTC
            val setUTC = sunTimesUTC.sunsetUTC
            
            val peakSunriseHour = ((riseUTC + peakOffsetHours) % 24.0 + 24.0) % 24.0
            val peakSunsetHour = ((setUTC + peakOffsetHours) % 24.0 + 24.0) % 24.0
            
            val totalDaylightHours = ((setUTC - riseUTC) % 24.0 + 24.0) % 24.0
            val (daylightH, daylightM) = splitRoundedHoursMinutes(totalDaylightHours)
            
            val geometry = resolveAlpineWindowGeometry(riseUTC, setUTC)
            val peakAlpineStartHour = (peakSunriseHour - 2.0 + 24.0) % 24.0
            val peakAlpineEndHour = (peakSunsetHour - 4.0 + 24.0) % 24.0
            
            val formattedSunrise = com.example.ui.util.AstronomicalCalculator.formatFractionalHour(peakSunriseHour)
            val formattedSunset = com.example.ui.util.AstronomicalCalculator.formatFractionalHour(peakSunsetHour)
            val formattedAlpineStart = com.example.ui.util.AstronomicalCalculator.formatFractionalHour(peakAlpineStartHour)
            val formattedAlpineEnd = com.example.ui.util.AstronomicalCalculator.formatFractionalHour(peakAlpineEndHour)
            
            val alpineStartP = if (geometry != null) {
                "\u200E" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(formattedAlpineStart)
            } else {
                "غیرقابل اجرا"
            }
            val alpineEndP = if (geometry != null) {
                "\u200E" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(formattedAlpineEnd)
            } else {
                "غیرقابل اجرا"
            }
            val sunriseP = "\u200E" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(formattedSunrise)
            val sunsetP = "\u200E" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(formattedSunset)
            val totalDaylightP = "\u200E${com.example.ui.util.PersianDateHelper.formatToPersianDigits(daylightH)} ساعت و \u200E${com.example.ui.util.PersianDateHelper.formatToPersianDigits(daylightM)} دقیقه"
            
            DailySunStats(
                sunrisePersian = sunriseP,
                sunsetPersian = sunsetP,
                totalDaylightPersian = totalDaylightP,
                alpineStartPersian = alpineStartP,
                alpineEndPersian = alpineEndP
            )
        } else {
            if (sunTimesUTC?.isAlwaysAbove == true) {
                DailySunStats(
                    sunrisePersian = "روشن دائم",
                    sunsetPersian = "روشن دائم",
                    totalDaylightPersian = "۲۴ ساعت روشنایی مداوم قطبی",
                    alpineStartPersian = "غیرقابل اجرا",
                    alpineEndPersian = "غیرقابل اجرا"
                )
            } else if (sunTimesUTC?.isAlwaysBelow == true) {
                DailySunStats(
                    sunrisePersian = "تاریک دائم",
                    sunsetPersian = "تاریک دائم",
                    totalDaylightPersian = "۰ ساعت (تاریکی مداوم قطبی)",
                    alpineStartPersian = "غیرقابل اجرا",
                    alpineEndPersian = "غیرقابل اجرا"
                )
            } else {
                DailySunStats(
                    sunrisePersian = "نامشخص",
                    sunsetPersian = "نامشخص",
                    totalDaylightPersian = "داده نجومی کافی برای محاسبه مدت روشنایی روز در دسترس نیست",
                    alpineStartPersian = "نامشخص",
                    alpineEndPersian = "نامشخص"
                )
            }
        }
    }

    val sunrisePersian = sunStats.sunrisePersian
    val sunsetPersian = sunStats.sunsetPersian
    val totalDaylightPersian = sunStats.totalDaylightPersian
    val alpineStartPersian = sunStats.alpineStartPersian
    val alpineEndPersian = sunStats.alpineEndPersian

    val daylightReport = remember(sunTimesUTC, sunTimesUsable, currentHourUTC, isCurrentlyDaylight) {
        if (sunTimesUTC == null || (!sunTimesUTC.isAlwaysAbove && !sunTimesUTC.isAlwaysBelow && !sunTimesUsable)) {
            return@remember DaylightReport(
                status = "وضعیت روشنایی نامشخص",
                message = "داده‌های زمان طلوع و غروب خورشید در دسترس نیست؛ وضعیت روشنایی روز قابل محاسبه دقیق نیست.",
                riskLevel = isCurrentlyDaylight?.let {
                    RiskPolicy.daylight(isAvailable = true, isCurrentlyDaylight = it)
                },
                isDaylight = isCurrentlyDaylight == true
            )
        }
        
        if (sunTimesUTC.isAlwaysAbove) {
            return@remember DaylightReport(
                status = "روز قطبی مداوم",
                message = "خورشید در این تاریخ ۲۴ ساعته بالای افق است. روشنایی دائم برقرار است.",
                riskLevel = RiskPolicy.daylight(isAvailable = true, isPolarDay = true),
                isDaylight = true
            )
        }
        if (sunTimesUTC.isAlwaysBelow) {
            return@remember DaylightReport(
                status = "شب قطبی مداوم",
                message = "خورشید در این تاریخ طلوع نمی‌کند. تاریکی دائم برقرار است.",
                riskLevel = RiskPolicy.daylight(isAvailable = true, isPolarNight = true),
                isDaylight = false
            )
        }

        val riseUTC = sunTimesUTC.sunriseUTC
        val setUTC = sunTimesUTC.sunsetUTC
        if (riseUTC == null || setUTC == null || !riseUTC.isFinite() || !setUTC.isFinite()) {
            return@remember DaylightReport(
                status = "وضعیت روشنایی نامشخص",
                message = "داده‌های زمان طلوع و غروب خورشید ناقص است؛ وضعیت روشنایی روز قابل محاسبه دقیق نیست.",
                riskLevel = isCurrentlyDaylight?.let {
                    RiskPolicy.daylight(isAvailable = true, isCurrentlyDaylight = it)
                },
                isDaylight = isCurrentlyDaylight == true
            )
        }
        val currentDaylight = isCurrentlyDaylight ?: return@remember DaylightReport(
            status = "وضعیت روشنایی نامشخص",
            message = "وضعیت روشنایی روز از داده‌های موجود قابل تعیین نیست.",
            riskLevel = null,
            isDaylight = false
        )
        
        if (currentDaylight) {
            val remainingHours = if (currentHourUTC < setUTC) {
                setUTC - currentHourUTC
            } else {
                (setUTC + 24.0) - currentHourUTC
            }
            val (h, m) = splitRoundedHoursMinutes(remainingHours)
            val timeStr = if (h > 0) "\u200E${com.example.ui.util.PersianDateHelper.formatToPersianDigits(h)} ساعت و \u200E${com.example.ui.util.PersianDateHelper.formatToPersianDigits(m)} دقیقه" else "\u200E${com.example.ui.util.PersianDateHelper.formatToPersianDigits(m)} دقیقه"
            
            val shadowWarning = if (remainingHours <= 1.0) {
                "\n⚠️ سایه‌اندازی دره‌ای/ارتفاعات (Early Shadowing): نور مستقیم خورشید ۳۰ تا ۶۰ دقیقه زودتر از غروب نجومی به علت سایه دیواره‌ها و دره‌ها از دست می‌رود. سیستم روشنایی را آماده کنید."
            } else ""

            val advice = if (remainingHours < 3.0) {
                "⚠️ هشدار حساس: پنجره آلپاین رو به پایان است! کمتر از ۳ ساعت تا اتمام کامل روز وقت دارید، سریعاً به سمت پناهگاه ایمن حرکت کنید.$shadowWarning"
            } else {
                "✅ وضعیت مساعد: روشنایی اتمسفر فوقانی جهت پیمایش استاندارد کاملاً ایده آل است.$shadowWarning"
            }
            
            DaylightReport(
                status = "روشنایی روز برقرار است",
                message = "$timeStr تا غروب آفتاب و تاریک شدن جبهه صعود باقی مانده است.\n$advice",
                riskLevel = RiskPolicy.daylight(
                    isAvailable = true,
                    isCurrentlyDaylight = true,
                    remainingDaylightHours = remainingHours
                ),
                isDaylight = true
            )
        } else {
            val remainingHours = if (currentHourUTC < riseUTC) {
                riseUTC - currentHourUTC
            } else {
                (riseUTC + 24.0) - currentHourUTC
            }
            val (h, m) = splitRoundedHoursMinutes(remainingHours)
            val timeStr = if (h > 0) "\u200E${com.example.ui.util.PersianDateHelper.formatToPersianDigits(h)} ساعت و \u200E${com.example.ui.util.PersianDateHelper.formatToPersianDigits(m)} دقیقه" else "\u200E${com.example.ui.util.PersianDateHelper.formatToPersianDigits(m)} دقیقه"
            
            val isPostSunset = if (riseUTC < setUTC) currentHourUTC >= setUTC else (currentHourUTC >= setUTC && currentHourUTC < riseUTC)
            val nightStatus = if (isPostSunset) "تاریکی شب (پس از غروب آفتاب)" else "تاریکی شب (پیش از طلوع آفتاب)"

            DaylightReport(
                status = nightStatus,
                message = "آفتاب غروب کرده و تاریکی شب حاکم است. $timeStr تا شروع روشنایی روز و جلای جبهه صعود باقی مانده است.",
                riskLevel = RiskPolicy.daylight(isAvailable = true, isCurrentlyDaylight = false),
                isDaylight = false
            )
        }
    }

    val hazardInputs = remember(current, hourly, units, altitude) {
        resolveAlpineHazardInputs(current, hourly, units, altitude)
    }
    val currentWindSpeed = hazardInputs.windSpeedKmh
    val currentWindGusts = hazardInputs.windGustKmh
    val currentTemp = hazardInputs.tempC
    val currentCape = hazardInputs.capeJkg
    // اسکیل §21: کد ۹۵ (طوفان تندری) و کدهای ۹۶/۹۹ (با تگرگ) مخاطرهی حیاتیاند
    // حتی با باد ملایم؛ بدون این گارد، پنجره طلایی برای ساعت طوفانی «ایمن» رندر میشد.
    val isConvectiveHazard = hazardInputs.isConvectiveHazard
    val isWeatherHazardInAlpine = hazardInputs.isWeatherHazard
    val hasUnknownCriticalWeather = hazardInputs.hasUnknownCriticalWeather

    val alpineReport = remember(
        sunTimesUTC,
        sunTimesUsable,
        alpineGeometry,
        currentHourUTC,
        altitude,
        hazardInputs.isWindHazard,
        hazardInputs.isColdHazard,
        isWeatherHazardInAlpine,
        hasUnknownCriticalWeather,
        currentWindSpeed,
        currentWindGusts,
        currentTemp,
        current.weatherCode,
        currentCape
    ) {
        if (!sunTimesUsable) {
            val errMsg = if (sunTimesUTC == null) {
                "محاسبه زمان‌ها با مشکل مواجه شد. لطفاً دوباره تلاش کنید."
            } else if (sunTimesUTC.isAlwaysBelow || sunTimesUTC.isAlwaysAbove) {
                "محاسبات فنی به علت موقعیت قطبی در دسترس نیست."
            } else {
                "محاسبه زمان‌ها با مشکل مواجه شد. لطفاً دوباره تلاش کنید."
            }
            return@remember AlpineWindowReport(
                status = "خطا در پایش بازه آلپاین",
                message = errMsg,
                riskLevel = RiskPolicy.alpineWindow(isAvailable = false),
                icon = Icons.Default.Info,
                currentProgress = 0.0f,
                totalDurationText = "--",
                isInside = false
            )
        }

        val geometry = alpineGeometry
        if (geometry == null) {
            return@remember AlpineWindowReport(
                status = "بازه آلپاین در این روز وجود ندارد",
                message = "طول روز برای تشکیل پنجره آلپاین (حداقل ۲ ساعت روشنایی) کافی نیست؛ صعود در این تاریخ ایمن نیست.",
                riskLevel = RiskPolicy.alpineWindow(isAvailable = false),
                icon = Icons.Default.Info,
                currentProgress = 0.0f,
                totalDurationText = "--",
                isInside = false
            )
        }
        
        val alpineStartUTC = geometry.startUTC
        val alpineEndUTC = geometry.endUTC
        val totalAlpineHours = geometry.durationHours
        val (durationH, durationM) = splitRoundedHoursMinutes(totalAlpineHours)
        val totalAlpineDurationPersian = "\u200E${com.example.ui.util.PersianDateHelper.formatToPersianDigits(durationH)} ساعت و \u200E${com.example.ui.util.PersianDateHelper.formatToPersianDigits(durationM)} دقیقه"
        
        val isInside = if (alpineStartUTC < alpineEndUTC) {
            currentHourUTC >= alpineStartUTC && currentHourUTC < alpineEndUTC
        } else {
            currentHourUTC >= alpineStartUTC || currentHourUTC < alpineEndUTC
        }
        
        val progress = if (isInside) {
            val elapsed = if (currentHourUTC >= alpineStartUTC) currentHourUTC - alpineStartUTC else (currentHourUTC + 24.0) - alpineStartUTC
            (elapsed / totalAlpineHours).toFloat().coerceIn(0.0f, 1.0f)
        } else {
            val distToStart = if (currentHourUTC < alpineStartUTC) alpineStartUTC - currentHourUTC else (alpineStartUTC + 24.0) - currentHourUTC
            val distFromEnd = if (currentHourUTC >= alpineEndUTC) currentHourUTC - alpineEndUTC else (alpineEndUTC + 24.0) - currentHourUTC
            if (distToStart < distFromEnd) 0.0f else 1.0f
        }
        
        var status: String
        var message: String
        val distToStart = if (currentHourUTC < alpineStartUTC) alpineStartUTC - currentHourUTC else (alpineStartUTC + 24.0) - currentHourUTC
        val icon = if (!isInside) {
            if (hasUnknownCriticalWeather) Icons.Default.Warning
            else if (distToStart < 12.0) Icons.Default.Timer else Icons.Default.Warning
        } else if (isWeatherHazardInAlpine || hasUnknownCriticalWeather) {
            Icons.Default.Warning
        } else {
            Icons.Default.CheckCircle
        }
        
        if (isInside) {
            // فاصله تا پایان پنجره؛ هر دو طرف با wrap-around ۲۴ ساعته سنجیده میشود
            val remainingHours = if (currentHourUTC < alpineEndUTC) alpineEndUTC - currentHourUTC else (alpineEndUTC + 24.0) - currentHourUTC
            val (rh, rm) = splitRoundedHoursMinutes(remainingHours)
            val timeP = if (rh > 0) "\u200E${com.example.ui.util.PersianDateHelper.formatToPersianDigits(rh)} ساعت و \u200E${com.example.ui.util.PersianDateHelper.formatToPersianDigits(rm)} دقیقه" else "\u200E${com.example.ui.util.PersianDateHelper.formatToPersianDigits(rm)} دقیقه"
            
            if (isWeatherHazardInAlpine) {
                val pWind = currentWindSpeed?.let {
                    com.example.ui.util.PersianDateHelper.formatToPersianDigits(it.toInt())
                }
                val pGust = currentWindGusts?.takeIf { RiskPolicy.windGustOrNull(it, altitude) == RiskLevel.DANGER }?.let {
                    com.example.ui.util.PersianDateHelper.formatToPersianDigits(it.toInt())
                }
                val pTemp = currentTemp?.let {
                    com.example.ui.util.PersianDateHelper.formatToPersianDigits(it.toInt())
                }
                val isWindSpeedDanger = RiskPolicy.windSpeedOrNull(currentWindSpeed, altitude) == RiskLevel.DANGER
                val hazardCause = when {
                    isConvectiveHazard -> "خطر صاعقه و ناپایداری همرفتی (وضعیت تندری جبهه صعود)"
                    hazardInputs.isWindHazard -> when {
                        isWindSpeedDanger && pGust != null && pWind != null ->
                            "باد شدید ($pWind ک‌م/س) / تندباد ($pGust ک‌م/س)"
                        isWindSpeedDanger && pWind != null -> "باد شدید ($pWind ک‌م/س)"
                        pGust != null -> "تندباد شدید ($pGust ک‌م/س)"
                        pWind != null -> "باد شدید ($pWind ک‌م/س)"
                        else -> "باد شدید (سرعت نامشخص)"
                    }
                    currentTemp != null && pTemp != null -> "سرمای افراطی ($pTemp°C)"
                    else -> "سرمای افراطی (دمای نامشخص)"
                }
                status = "پنجره نوری فعال اما مخاطره‌آمیز (طوفان/باد)"
                message = "⚠️ عدم تطابق شرایط جوی با پنجره آلپاین: اگرچه از نظر زمان نوری داخل پنجره ایمن هستید، اما به دلیل $hazardCause، صعود پرخطر است. صعود پیشنهاد نمی‌شود!"
            } else if (hasUnknownCriticalWeather) {
                status = "داخل پنجره نوری (داده جوی نامشخص)"
                message = "⚠️ داده‌های دما، باد یا وضعیت جوی ناقص یا نامعتبر است؛ اگرچه از نظر زمان نوری داخل بازه پنجره آلپاین هستید، اما ایمنی شرایط جوی قابل تأیید نیست. پیش از صعود، داده‌های به‌روز را بررسی کنید و ارزیابی میدانی انجام دهید."
            } else {
                status = "داخل پنجره طلایی (ایمن)"
                message = "$timeP تا پایان پنجره طلایی و مهلت فرود ایمن باقی‌مانده است. بهترین و ایمن‌ترین بازه نوری اتمسفر جهت دستیابی به قله و بازگشت متعادل برقرار می‌باشد."
            }
        } else {
            if (distToStart < 12.0) {
                val (rh, rm) = splitRoundedHoursMinutes(distToStart)
                val timeP = if (rh > 0) "\u200E${com.example.ui.util.PersianDateHelper.formatToPersianDigits(rh)} ساعت و \u200E${com.example.ui.util.PersianDateHelper.formatToPersianDigits(rm)} دقیقه" else "\u200E${com.example.ui.util.PersianDateHelper.formatToPersianDigits(rm)} دقیقه"
                
                status = "قبل از پنجره طلایی"
                message = "بازه صعود آلپاین هنوز شروع نشده است. $timeP تا آغاز پنجره طلایی آلپاین باقی مانده است. زمان باقی‌مانده را صرف آمادگی تجهیزات فنی، مسیریابی نهایی و هیدراتاسیون کنید."
            } else {
                val distFromEnd = if (currentHourUTC >= alpineEndUTC) currentHourUTC - alpineEndUTC else (alpineEndUTC + 24.0) - currentHourUTC
                val (rh, rm) = splitRoundedHoursMinutes(distFromEnd)
                val timeP = if (rh > 0) "\u200E${com.example.ui.util.PersianDateHelper.formatToPersianDigits(rh)} ساعت و \u200E${com.example.ui.util.PersianDateHelper.formatToPersianDigits(rm)} دقیقه" else "\u200E${com.example.ui.util.PersianDateHelper.formatToPersianDigits(rm)} دقیقه"
                
                status = "خروج اضطراری (بازه تاریک)"
                message = "هشدار جدی ایمنی: $timeP از زمان نهایی دوربرگردان آلپاین سپری شده است! جبهه قله رو به سرما، صعود شبانه دشوار، بادهای شدید جبهه‌ای و تاریکی اتمسفر می‌رود. همین حالا ارتفاع کم کنید."
            }
        }
        
        AlpineWindowReport(
            status = status,
            message = message,
            riskLevel = when {
                isInside && hasUnknownCriticalWeather && !isWeatherHazardInAlpine -> null
                else -> RiskPolicy.alpineWindow(
                    isAvailable = true,
                    isInside = isInside,
                    hasWeatherHazard = isWeatherHazardInAlpine,
                    hoursUntilStart = distToStart
                )
            },
            icon = icon,
            currentProgress = progress,
            totalDurationText = totalAlpineDurationPersian,
            isInside = isInside
        )
    }

    val moonDetails = remember(mountain, altitude, todayNoonUTC, statsTick, peakOffsetHours, isCurrentlyDaylight) {
        try {
            val isTodaySelected = try {
                val nowUTC = java.util.Date()
                val mountainTimeMs = nowUTC.time + (peakOffsetHours * 3600000.0).toLong()
                
                val calMountainNow = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
                calMountainNow.timeInMillis = mountainTimeMs
                
                val calTarget = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
                calTarget.time = todayNoonUTC
                
                calMountainNow.get(java.util.Calendar.YEAR) == calTarget.get(java.util.Calendar.YEAR) &&
                calMountainNow.get(java.util.Calendar.DAY_OF_YEAR) == calTarget.get(java.util.Calendar.DAY_OF_YEAR)
            } catch (e: Exception) {
                true
            }
            
            val calculationDate = if (isTodaySelected) {
                java.util.Date()
            } else {
                val nowCal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
                val targetCal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
                    time = todayNoonUTC
                    set(java.util.Calendar.HOUR_OF_DAY, nowCal.get(java.util.Calendar.HOUR_OF_DAY))
                    set(java.util.Calendar.MINUTE, nowCal.get(java.util.Calendar.MINUTE))
                    set(java.util.Calendar.SECOND, nowCal.get(java.util.Calendar.SECOND))
                    set(java.util.Calendar.MILLISECOND, nowCal.get(java.util.Calendar.MILLISECOND))
                }
                targetCal.time
            }

            val details = com.example.ui.util.AstronomicalCalculator.getLunarDetails(
                latitude = mountain.latitude,
                longitude = mountain.longitude,
                elevation = altitude.toDouble(),
                date = calculationDate,
                tzOffset = peakOffsetHours
            )
            
            val stableMoonTimes = com.example.ui.util.AstronomicalCalculator.calculateMoonriseSunsetUTC(
                latitude = mountain.latitude,
                longitude = mountain.longitude,
                elevation = altitude.toDouble(),
                date = todayNoonUTC,
                tzOffset = peakOffsetHours
            )
            
            val riseUTC = stableMoonTimes.moonriseUTC
            val setUTC = stableMoonTimes.moonsetUTC

            val localRise = riseUTC?.let { ((it + peakOffsetHours) % 24.0 + 24.0) % 24.0 }
            val localSet = setUTC?.let { ((it + peakOffsetHours) % 24.0 + 24.0) % 24.0 }

            val hasValidMoonTimes = when {
                stableMoonTimes.isAlwaysAbove && stableMoonTimes.isAlwaysBelow -> false
                stableMoonTimes.isAlwaysAbove || stableMoonTimes.isAlwaysBelow -> true
                else -> {
                    val r = riseUTC
                    val s = setUTC
                    r != null && s != null && r.isFinite() && s.isFinite() &&
                        r in 0.0..24.0 && s in 0.0..24.0 &&
                        localRise?.isFinite() == true && localSet?.isFinite() == true
                }
            }

            val riseStr = if (stableMoonTimes.isAlwaysAbove) {
                "دائم"
            } else if (stableMoonTimes.isAlwaysBelow) {
                "--:--"
            } else {
                com.example.ui.util.AstronomicalCalculator.formatFractionalHour(localRise)
            }
            val setStr = if (stableMoonTimes.isAlwaysAbove) {
                "دائم"
            } else if (stableMoonTimes.isAlwaysBelow) {
                "--:--"
            } else {
                com.example.ui.util.AstronomicalCalculator.formatFractionalHour(localSet)
            }

            val riseStrPersian = if (riseStr == "دائم" || riseStr.contains("-")) riseStr else "\u200E" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(riseStr)
            val setStrPersian = if (setStr == "دائم" || setStr.contains("-")) setStr else "\u200E" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(setStr)

            // Mathematically precise real-time above-horizon calculation using spherical trigonometry
            val currentAltitude = com.example.ui.util.AstronomicalCalculator.getMoonAltitude(
                latitude = mountain.latitude,
                longitude = mountain.longitude,
                elevation = altitude.toDouble(),
                date = calculationDate
            )
            val isMoonInSky = com.example.ui.util.AstronomicalCalculator.isMoonAboveHorizon(
                latitude = mountain.latitude,
                longitude = mountain.longitude,
                elevation = altitude.toDouble(),
                date = calculationDate
            )

            val illuminationPercent = details.illuminationPercent

            // Effective summit atmospheric moon luminosity is modeled as phase illumination * sin(altitude) if night, else 0%
            val effectiveIlluminationPercent = if (isMoonInSky && isCurrentlyDaylight == false) {
                val altRad = Math.toRadians(currentAltitude)
                val factor = Math.sin(altRad).coerceIn(0.0, 1.0)
                illuminationPercent * factor
            } else {
                0.0
            }

            val isValid = details.phaseName.isNotBlank() &&
                details.phaseSymbol.isNotBlank() &&
                illuminationPercent.isFinite() && illuminationPercent in 0.0..100.0 &&
                details.ageDays.isFinite() && details.ageDays in 0.0..31.0 &&
                currentAltitude.isFinite() && currentAltitude in -90.0..90.0 &&
                effectiveIlluminationPercent.isFinite() &&
                effectiveIlluminationPercent in 0.0..100.0 &&
                hasValidMoonTimes
            if (!isValid) return@remember unavailableMoonStats()

            val intensityLabel = when {
                isCurrentlyDaylight == null -> "وضعیت نور روز نامشخص است؛ شدت مؤثر مهتاب قابل ارزیابی نیست"
                !isMoonInSky -> "فاقد بازتاب (ماه زیر خط افق کوهستان است)"
                isCurrentlyDaylight == true -> "غیرقابل رویت (نور خورشید مانع بازتاب موثر مهتاب است)"
                effectiveIlluminationPercent >= 80.0 -> "شدت بسیار قوی - روشنایی کامل جبهه‌ای جهت صعودهای گرید شبانه"
                effectiveIlluminationPercent >= 45.0 -> "شدت متوسط - سایه‌اندازی مناسب یال‌ها و تسهیل ملموس هدگیری"
                effectiveIlluminationPercent >= 15.0 -> "شدت ضعیف - نفوذ نوری کم، استفاده مداوم سیستم روشنایی الزامیست"
                else -> "شدت ناچیز و تاریک - جبهه بدون بازتاب فعال اتمسفری، صعود در ظلمت کامل"
            }
            val intensityLevel = isCurrentlyDaylight?.let { daylight ->
                RiskPolicy.moonlight(
                    effectiveIlluminationPercent = effectiveIlluminationPercent,
                    isMoonInSky = isMoonInSky,
                    isCurrentlyDaylight = daylight
                )
            }

            val stateText = if (isMoonInSky) "بله، بالای افق جبهه مستقر است" else "خیر، در حال حاضر زیر افق کوهستان است"

            MoonStats(
                phaseName = details.phaseName,
                phaseSymbol = details.phaseSymbol,
                illuminationPercent = illuminationPercent,
                moonrise = riseStrPersian,
                moonset = setStrPersian,
                isInSky = isMoonInSky,
                stateText = stateText,
                intensity = intensityLabel,
                intensityLevel = intensityLevel,
                isValid = true,
                ageDays = details.ageDays,
                effectiveIlluminationPercent = effectiveIlluminationPercent,
                currentAltitude = currentAltitude
            )
        } catch (e: Exception) {
            unavailableMoonStats()
        }
    }

    val daylightTone = RiskPalette.tone(daylightReport.riskLevel, isDark)
    val daylightColor = daylightTone.tint

    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, daylightTone.border),
                colors = CardDefaults.cardColors(
                    containerColor = daylightTone.container
                )
            ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp)
        ) {
            // ساعت محلی قله (زنده)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp)
                    .background(getAccentColor().copy(alpha = 0.06f), RoundedCornerShape(12.dp))
                    .border(1.dp, getAccentColor().copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = "Peak Local Time",
                    tint = getAccentColor(),
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = statsPeakLocalTimeText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = getTextColor()
                )
            }

            // Header: Completely responsive Title and separate Status Row to prevent wrap overlap
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(RoundedCornerShape(100))
                            .background(daylightColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "پایش نور روز و محاسبات نجومی صعود",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = daylightTone.tint,
                        letterSpacing = 0.5.sp
                    )
                }
                
                Spacer(modifier = Modifier.height(6.dp))
                
                // Status Badge sitting securely on its own line alongside the Precision indicator
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(100),
                        color = daylightTone.container,
                        border = BorderStroke(1.dp, daylightTone.border)
                    ) {
                        Text(
                            text = "وضعیت: ${daylightReport.status}",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black,
                            color = daylightColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(RoundedCornerShape(100))
                                .background(calculationPrecisionColor)
                        )
                        Text(
                            text = "محاسبه: $calculationPrecisionText",
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = calculationPrecisionColor
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Main Sunrise/Sunset Horizontal Panel (supports large font scales and perfect light contrast)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Sunrise Card
                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    border = getCardBorderStroke(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.55f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isDark) Color(0xFFFFB300).copy(alpha = 0.12f) else Color(0xFFFFB300).copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = WeatherMetricIcons.Sunrise,
                                contentDescription = "طلوع آفتاب",
                                tint = if (isDark) Color(0xFFFFB300) else Color(0xFFD97706),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "طلوع آفتاب",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = getTextColor(0.5f),
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = sunrisePersian,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Black,
                                color = getTextColor(),
                                maxLines = 1
                            )
                        }
                    }
                }

                // Sunset Card
                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    border = getCardBorderStroke(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.55f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isDark) Color(0xFFFF5252).copy(alpha = 0.12f) else Color(0xFFFF5252).copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = WeatherMetricIcons.Sunset,
                                contentDescription = "غروب آفتاب",
                                tint = if (isDark) Color(0xFFFF5252) else Color(0xFFB91C1C),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "غروب آفتاب",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = getTextColor(0.5f),
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = sunsetPersian,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Black,
                                color = getTextColor(),
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Visual Timeline / Progress Bar representing Day
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isDark) Color.White.copy(alpha = 0.02f) else Color(0xFFF8FAFC))
                    .border(1.dp, if (isDark) getTextColor(0.04f) else Color(0xFFE2E8F0), RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "کل زمان روشنایی اتمسفر:",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = getTextColor(0.7f),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = totalDaylightPersian,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        color = getAccentColor()
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 24h day-to-night timeline bar
                val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(100))
                    ) {
                        val w = size.width
                        val h = size.height
                        val segmentWidth = w / 240f
                        
                        val riseHour = sunriseLocal
                        val setHour = sunsetLocal
                        val dawnHour = dawnLocal
                        val duskHour = duskLocal
                        for (i in 0 until 240) {
                            val hourVal = i * 0.1
                            val color = when {
                                isPolarDay -> {
                                    if (isDark) Color(0xFFFCD34D) else Color(0xFFF59E0B)
                                }
                                isPolarNight || !sunTimesUsable ||
                                    riseHour == null || setHour == null -> {
                                    if (isDark) Color(0xFF1E293B) else Color(0xFF94A3B8)
                                }
                                riseHour != null && setHour != null &&
                                    isHourInInterval(hourVal, riseHour, setHour) -> {
                                    if (isDark) Color(0xFFFCD34D) else Color(0xFFF59E0B) // Golden Daylight
                                }
                                dawnHour != null && riseHour != null &&
                                    isHourInInterval(hourVal, dawnHour, riseHour) -> {
                                    Color(0xFF6366F1) // Indigo Dawn
                                }
                                setHour != null && duskHour != null &&
                                    isHourInInterval(hourVal, setHour, duskHour) -> {
                                    Color(0xFFEC4899) // Pink Dusk
                                }
                                else -> {
                                    if (isDark) Color(0xFF1E293B) else Color(0xFF94A3B8) // Deep Night
                                }
                            }
                            val x = if (isRtl) {
                                w - (i + 1) * segmentWidth
                            } else {
                                i * segmentWidth
                            }
                            drawRect(
                                color = color,
                                topLeft = Offset(x, 0f),
                                size = Size(segmentWidth + 0.5f, h)
                            )
                        }
                    }

                    // Dynamic live hour pin indicator
                    val ratio = (currentHourLocal / 24f).coerceIn(0f, 1f)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (ratio > 0.001f) {
                            Spacer(modifier = Modifier.weight(ratio))
                        }
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(RoundedCornerShape(100))
                                .background(Color.White)
                                .border(3.5.dp, getAccentColor(), RoundedCornerShape(100)),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(4.dp)
                                    .clip(RoundedCornerShape(100))
                                    .background(getAccentColor())
                            )
                        }
                        if (ratio < 0.999f) {
                            Spacer(modifier = Modifier.weight(1f - ratio))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Time Labels below the timeline
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "گرگومیش ناوبری: $dawnPersian",
                        fontSize = 8.5.sp,
                        color = getTextColor(0.55f),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "طلوع: $sunrisePersian",
                        fontSize = 8.5.sp,
                        color = getTextColor(0.55f),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "غروب: $sunsetPersian",
                        fontSize = 8.5.sp,
                        color = getTextColor(0.55f),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "تاریکی: $duskPersian",
                        fontSize = 8.5.sp,
                        color = getTextColor(0.55f),
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Small legend keys
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(modifier = Modifier.size(6.dp).clip(RoundedCornerShape(100)).background(if (isDark) Color(0xFF1E293B) else Color(0xFF94A3B8)))
                        Text("شب", fontSize = 7.5.sp, color = getTextColor(0.5f), fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(modifier = Modifier.size(6.dp).clip(RoundedCornerShape(100)).background(Color(0xFF6366F1)))
                        Text("سپیده‌دم", fontSize = 7.5.sp, color = getTextColor(0.5f), fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(modifier = Modifier.size(6.dp).clip(RoundedCornerShape(100)).background(if (isDark) Color(0xFFFCD34D) else Color(0xFFF59E0B)))
                        Text("روز", fontSize = 7.5.sp, color = getTextColor(0.5f), fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(modifier = Modifier.size(6.dp).clip(RoundedCornerShape(100)).background(Color(0xFFEC4899)))
                        Text("غروب/شفق", fontSize = 7.5.sp, color = getTextColor(0.5f), fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = if (isDark) getTextColor(0.06f) else Color(0xFFE2E8F0), thickness = 1.dp)
                Spacer(modifier = Modifier.height(10.dp))

                // Real-time live countdown / remaining daylight status report
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 5.dp)
                            .size(6.dp)
                            .clip(RoundedCornerShape(100))
                            .background(daylightColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "وضعیت نور زنده اتمسفر (${daylightReport.status}):",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = daylightColor,
                            lineHeight = 15.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = daylightReport.message,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = getTextColor(0.85f),
                            lineHeight = 15.sp
                        )
                    }
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    // Stands alone: Card #2: "دیسپچ نجومی ماه و صعود شبانه قله"
    val moonTone = RiskPalette.tone(if (moonDetails.isValid) moonDetails.intensityLevel else null, isDark)
    val moonStatusColor = moonTone.tint

    val moonStatusText = when {
        !moonDetails.isValid -> "وضعیت: اطلاعات نجومی ماه نامشخص"
        isCurrentlyDaylight == true -> "وضعیت: روز فعال (روشنایی خورشید)"
        isCurrentlyDaylight == null -> "وضعیت: روشنایی روز نامشخص"
        moonDetails.isInSky -> {
            if (moonDetails.effectiveIlluminationPercent >= 45.0) "وضعیت: نور ماه مطلوب (ایمن/کمکی)" else "وضعیت: مهتاب ضعیف (نیاز به هدلامپ)"
        }
        else -> "وضعیت: ماه زیر افق (تاریکی مطلق/توجه)"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, moonTone.border),
        colors = CardDefaults.cardColors(
            containerColor = moonTone.container
        )
    ) {
        val horizonLevel: RiskLevel? = if (moonDetails.isValid && isCurrentlyDaylight == false) moonDetails.intensityLevel else null
        val horizonTone = RiskPalette.tone(horizonLevel, isDark)
        val horizonColor = horizonTone.tint

        val horizonMessage = remember(
            moonDetails.isInSky,
            moonDetails.effectiveIlluminationPercent,
            moonDetails.isValid,
            isCurrentlyDaylight
        ) {
            if (!moonDetails.isValid) {
                "اطلاعات نجومی ماه در دسترس نیست؛ برنامه‌ریزی ناوبری شبانه را با روشنایی مصنوعی و احتیاط انجام دهید."
            } else if (isCurrentlyDaylight == true) {
                "با توجه به حضور آفتاب در آسمان و روشنایی روز، درخشندگی ماه فاقد کارکرد نوری در ناوبری است."
            } else if (isCurrentlyDaylight == null) {
                "وضعیت روشنایی روز از داده‌های نجومی و مشاهده‌های جوی در دسترس نیست؛ ارزیابی نور مهتاب نیازمند بررسی شرایط نور محیط است."
            } else if (moonDetails.isInSky) {
                if (moonDetails.effectiveIlluminationPercent >= 45.0) {
                    "ماه بالای خط افق جبهه مستقر است و با بازتاب نور اتمسفری، مسیریابی در صعود را تسهیل می‌کند."
                } else {
                    "ماه بالای افق است اما بازتاب مؤثر آن برای ناوبری کافی نیست؛ استفاده از هدلامپ الزامی است."
                }
            } else {
                "ماه در حال حاضر زیر افق کوهستان قرار دارد. صعود در تاریکی مطلق و ظلمت کامل کوهستان رقم خواهد خورد."
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp)
        ) {
            // Header: Completely responsive Title and separate Status Row to prevent wrap overlap
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = WeatherMetricIcons.Moon,
                        contentDescription = null,
                        tint = moonStatusColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "دیسپچ نجومی ماه و صعود شبانه قله",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = moonTone.tint,
                        letterSpacing = 0.5.sp
                    )
                }
                
                Spacer(modifier = Modifier.height(6.dp))
                
                // Status Badge and precision indicator row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(100),
                        color = moonTone.container,
                        border = BorderStroke(1.dp, moonTone.border)
                    ) {
                        Text(
                            text = moonStatusText,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black,
                            color = moonStatusColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }

                    val moonPrecisionText = if (moonDetails.isValid) "دقیق (Meeus)" else "نامشخص"
                    val moonPrecisionLevel =
                        if (moonDetails.isValid) RiskLevel.SAFE else null
                    val moonPrecisionColor = RiskPalette.tint(moonPrecisionLevel, isDark)

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(RoundedCornerShape(100))
                                .background(moonPrecisionColor)
                        )
                        Text(
                            text = "محاسبه: $moonPrecisionText",
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = moonPrecisionColor
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Beautiful full-width Moon Phase Container (highly responsive and adaptive to colors)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (isDark) Color(0xFF151A2E) else Color(0xFFF1F5F9))
                    .border(1.dp, if (isDark) Color(0xFF283593).copy(alpha = 0.4f) else Color(0xFFCBD5E1), RoundedCornerShape(18.dp))
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Moon Phase Visual (perfect alignment)
                if (moonDetails.isValid) {
                    MoonPhaseCanvas(
                        illuminationPercent = moonDetails.illuminationPercent.toInt(),
                        ageDays = moonDetails.ageDays,
                        phaseName = moonDetails.phaseName,
                        modifier = Modifier.size(76.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier.size(76.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "نامشخص",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = getTextColor(0.55f)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                
                // Dynamic Moon Phase Badge on a complete full-width row / beautiful display style
                Surface(
                    shape = RoundedCornerShape(100),
                    color = if (isDark) Color(0xFF3F51B5).copy(alpha = 0.16f) else Color(0xFFE2E8F0),
                    border = BorderStroke(1.dp, if (isDark) Color(0xFF3F51B5).copy(alpha = 0.35f) else Color(0xFFCBD5E1))
                ) {
                    Text(
                        text = if (moonDetails.isValid) {
                            "${moonDetails.phaseSymbol} ${moonDetails.phaseName}"
                        } else {
                            "فاز ماه نامشخص"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isDark) Color(0xFFC5CAE9) else Color(0xFF1A237E),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Atmosphere Illumination & Progress Board
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isDark) Color.White.copy(alpha = 0.02f) else Color(0xFFF8FAFC))
                    .border(1.dp, if (isDark) getTextColor(0.04f) else Color(0xFFE2E8F0), RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                // 1. Lunar Disk Illumination (Phase)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = WeatherMetricIcons.Moon,
                        contentDescription = null,
                        tint = if (isDark) Color(0xFF9FA8DA) else Color(0xFF3F51B5),
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "بخش روشن دیسک ماه (فاز):",
                        fontSize = 11.sp,
                        color = getTextColor(0.6f),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (moonDetails.isValid) {
                            "\u200E" + PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", moonDetails.illuminationPercent)) + "%"
                        } else {
                            "نامشخص"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) Color(0xFF9FA8DA) else Color(0xFF3F51B5)
                    )
                }
                
                Spacer(modifier = Modifier.height(6.dp))
                
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(100))
                        .background(if (isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFE2E8F0))
                ) {
                    if (moonDetails.isValid) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((moonDetails.illuminationPercent / 100.0).toFloat().coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(100))
                                .background(if (isDark) Color(0xFF3F51B5) else Color(0xFF4F46E5))
                        )
                    }
                }
                
                Spacer(modifier = Modifier.height(14.dp))
                
                // 2. Real-time Effective Mountain Atmosphere Brightness
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isCurrentlyDaylight == true) WeatherMetricIcons.Sun else WeatherMetricIcons.Moon,
                        contentDescription = null,
                        tint = if (isDark) Color(0xFFFF4081) else Color(0xFFDB2777),
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "درخشندگی مؤثر اتمسفر قله (واقعی):",
                        fontSize = 11.sp,
                        color = getTextColor(0.7f),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (moonDetails.isValid) {
                            "\u200E" + PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", moonDetails.effectiveIlluminationPercent)) + "%"
                        } else {
                            "نامشخص"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black,
                        color = if (isDark) Color(0xFFFF4081) else Color(0xFFDB2777)
                    )
                }
                
                Spacer(modifier = Modifier.height(8.dp))
                
                // High-fidelity dynamic progress bar for effective brightness
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(100))
                        .background(if (isDark) Color.White.copy(alpha = 0.06f) else Color(0xFFE2E8F0))
                ) {
                    if (moonDetails.isValid) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((moonDetails.effectiveIlluminationPercent / 100.0).toFloat().coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(100))
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            if (isDark) Color(0xFF3F51B5) else Color(0xFF4F46E5),
                                            if (isDark) Color(0xFFFF4081) else Color(0xFFEC4899)
                                        )
                                    )
                                )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Moonrise Card
                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    border = getCardBorderStroke(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.55f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isDark) Color(0xFF3F51B5).copy(alpha = 0.12f) else Color(0xFF3F51B5).copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = WeatherMetricIcons.Moon,
                                contentDescription = "طلوع ماه",
                                tint = if (isDark) Color(0xFF9FA8DA) else Color(0xFF3F51B5),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "طلوع ماه",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = getTextColor(0.5f),
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = moonDetails.moonrise,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Black,
                                color = getTextColor(),
                                maxLines = 1
                            )
                        }
                    }
                }

                // Moonset Card
                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    border = getCardBorderStroke(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.55f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isDark) Color(0xFFE91E63).copy(alpha = 0.12f) else Color(0xFFE91E63).copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = WeatherMetricIcons.Moon,
                                contentDescription = "غروب ماه",
                                tint = if (isDark) Color(0xFFF48FB1) else Color(0xFFBE185D),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "غروب ماه",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = getTextColor(0.5f),
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = moonDetails.moonset,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Black,
                                color = getTextColor(),
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Horizon Status Banner
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(horizonTone.container)
                    .border(1.dp, horizonTone.border, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(RoundedCornerShape(100))
                        .background(horizonColor)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = horizonMessage,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = getTextColor(0.85f),
                    lineHeight = 15.sp,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Unified Smart Astronomical & Technical Climbing Dispatch Box
            val advisoryMessage = remember(moonDetails.isInSky, moonDetails.isValid, moonDetails.illuminationPercent, moonDetails.effectiveIlluminationPercent, isCurrentlyDaylight, moonDetails.moonrise, currentTemp, altitude) {
                val effectiveIllumFormatted = "\u200E" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", moonDetails.effectiveIlluminationPercent))
                val rawIllumFormatted = "\u200E" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", moonDetails.illuminationPercent))
                val altFormatted = "\u200E" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(altitude)
                
                val snowAlbedoNote = if ((currentTemp != null && currentTemp <= 0.0) || altitude >= 3000) {
                    "\n• شاخص بازتاب برف (Snow Albedo): به علت بازتاب ۸۰٪ نور ماه از سطح برف و رقت جو در ارتفاع $altFormatted متری، دید شبانه تقویت شده است (احتمال خیرگی برفی شبانه)."
                } else ""

                if (!moonDetails.isValid) {
                    "• وضعیت نور: اطلاعات نجومی ماه در دسترس نیست؛ نمی‌توان روی مهتاب برای ناوبری شبانه حساب کرد.\n• تجهیزات لازم: هدلامپ بالای ۳۰۰ لومن با باتری پشتیبان + سیستم‌های ناوبری فعال آفلاین\n• توصیه فنی: برنامه‌ریزی صعود شبانه را با فرض تاریکی مطلق و روشنایی مصنوعی انجام دهید."
                } else if (isCurrentlyDaylight == true) {
                    "• وضعیت نور: روز فعال (روشنایی کامل خورشید)\n• دید محیطی: دید افقی کامل و ایده‌آل جبهه‌ها و یال‌های صعود بدون نیاز به روشنایی مصنوعی.\n• توصیه فنی: نیازی به پایش شدت مهتاب در حضور روشنایی مستقیم خورشید نیست."
                } else if (isCurrentlyDaylight == null) {
                    "• وضعیت نور: وضعیت روشنایی روز نامشخص است؛ ارزیابی دقیق نور مهتاب ممکن نیست.\n• تجهیزات لازم: هدلامپ و سیستم ناوبری فعال را با احتیاط همراه داشته باشید.\n• توصیه فنی: پیش از صعود، وضعیت نور محیط و زمان محلی را با مشاهدات میدانی بررسی کنید."
                } else if (!moonDetails.isInSky) {
                    val timingNote = if (moonDetails.illuminationPercent >= 40.0) {
                        "\n• ⚠️ عدم همزمانی حضور ماه: فاز ماه $rawIllumFormatted٪ است، اما طلوع آن ساعت ${moonDetails.moonrise} می‌باشد. تا قبل از طلوع، پیمایش در تاریکی مطلق (بدون مهتاب) است!"
                    } else ""
                    "• وضعیت نور: تاریکی مطلق (ماه زیر افق / بازتاب نوری فعال: ۰٪)$timingNote\n• تجهیزات لازم: هدلامپ بالای ۳۰۰ لومن با باتری پشتیبان + سیستم‌های ناوبری فعال آفلاین\n• هشدار صعود: ریسک شدید خطای دید، انحراف از یال‌های فنی و مواجهه با عوارض پنهان محیطی."
                } else if (moonDetails.effectiveIlluminationPercent >= 45.0) {
                    "• وضعیت نور: روشنایی مطلوب طبیعی (ماه بالای افق / درخشندگی مؤثر اتمسفر: $effectiveIllumFormatted٪ - فاز ماه: $rawIllumFormatted٪)$snowAlbedoNote\n• دید محیطی: پایش مناسب چشمی یخچال‌ها، دهلیزها و خط‌الرأس‌های سنگی در فواصل دور\n• توصیه فنی: صعود با حالت بهینه هدلامپ جهت ذخیره انرژی باتری و جلوگیری از خستگی چشم."
                } else {
                    "• وضعیت نور: تاریکی نسبی کوهستان (ماه بالای افق / هلال ضعیف یا درخشندگی ناچیز مؤثر: $effectiveIllumFormatted٪)$snowAlbedoNote\n• محدودیت دید: عدم امکان تشخیص عوارض سنگی بزرگ و دهلیزهای دوردست با چشم غیرمسلح\n• توصیه فنی: استفاده مداوم از هدلامپ با حالت استاندارد و تکیه بر ابزار ناوبری جهت ردیابی ایمن مسیر."
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(moonTone.container, RoundedCornerShape(14.dp))
                    .border(1.dp, moonTone.border, RoundedCornerShape(14.dp))
                    .padding(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 5.dp)
                            .size(7.dp)
                            .clip(RoundedCornerShape(100))
                            .background(moonTone.tint)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "راهنمای سناریوی صعود و دیسپچ نوری شبانه:",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = moonTone.tint
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = advisoryMessage,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = getTextColor(),
                            lineHeight = 17.sp
                        )
                    }
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    // Alpine Golden Safe Climbing Window Callout & Professional Mountaineering Dispatch
    val alpineTone = RiskPalette.tone(alpineReport.riskLevel, isDark)
    val alpineColor = alpineTone.tint
    val alpineSafeColor = RiskPalette.tint(RiskLevel.SAFE, isDark)
    val alpineCautionColor = RiskPalette.tint(RiskLevel.CAUTION, isDark)
    val alpineDangerColor = RiskPalette.tint(RiskLevel.DANGER, isDark)
    
    val textPrimary = if (isDark) Color.White else Color(0xFF1B2A1E)
    val textSecondary = if (isDark) Color.White.copy(alpha = 0.4f) else Color(0xFF4E6352)
    val sliderBg = if (isDark) Color.White.copy(alpha = 0.01f) else Color(0xFFE8F3EB)
    val sliderBorder = if (isDark) Color.White.copy(alpha = 0.03f) else Color(0xFFD0E6D6)
    val alpineSubCardBg = if (isDark) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.55f)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, alpineTone.border),
        colors = CardDefaults.cardColors(
            containerColor = alpineTone.container
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp)
        ) {
            // Header: Completely responsive Title and separate Status Row to prevent wrap overlap
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Safe Window Icon",
                        tint = alpineColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "پنجره طلایی صعود ایمن (بازه آلپاین)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = alpineTone.tint,
                        letterSpacing = 0.5.sp
                    )
                }
                
                Spacer(modifier = Modifier.height(6.dp))
                
                // Status Badge sitting securely on its own line
                Surface(
                    shape = RoundedCornerShape(100),
                    color = alpineTone.container,
                    border = BorderStroke(1.dp, alpineTone.border)
                ) {
                    Text(
                        text = "وضعیت: ${alpineReport.status}",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        color = alpineColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Sub-Parameter Grid Layout (Optimized Layout structure to prevent wrapping)
            // Row 1: Start and Deadline side-by-side
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Start of Window Card
                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    border = getCardBorderStroke(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.55f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isDark) Color(0xFFFFD54F).copy(alpha = 0.12f) else Color(0xFFFFD54F).copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = WeatherMetricIcons.Sun,
                                contentDescription = "شروع صعود ایمن",
                                tint = if (isDark) Color(0xFFFFD54F) else Color(0xFFD97706),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "شروع صعود ایمن",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = getTextColor(0.5f),
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = alpineStartPersian,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Black,
                                color = getTextColor(),
                                maxLines = 1
                            )
                        }
                    }
                }

                // Turnaround/Deadline Limit Card
                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    border = getCardBorderStroke(alpineDangerColor),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.55f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(alpineDangerColor.copy(alpha = if (isDark) 0.12f else 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = "Turnaround limit",
                                tint = alpineDangerColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "سررسید فرود",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = alpineDangerColor.copy(alpha = if (isDark) 0.7f else 1f),
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = alpineEndPersian,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Black,
                                color = alpineDangerColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Row 2: Total Active Safety Window Duration occupying its own horizontal line to handle long strings
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (isDark) Color.White.copy(alpha = 0.03f) else Color.Black.copy(alpha = 0.05f)),
                colors = CardDefaults.cardColors(
                    containerColor = alpineSubCardBg
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Timer,
                        contentDescription = null,
                        tint = alpineSafeColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "فرجه آزاد صعود ایمن (کل بازه فعال):",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = textSecondary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = alpineReport.totalDurationText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        color = alpineSafeColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Dynamic Progress Slider specifically calibrating the Alpine Golden Window
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(sliderBg, RoundedCornerShape(14.dp))
                    .border(1.dp, sliderBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "شبیه‌ساز وضعیت لحظه‌ای در پنجره آلپاین:",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = textSecondary
                    )
                    Text(
                        text = when {
                            !hasAlpineWindow -> if (sunTimesUsable) "بازه کافی نیست" else "نامشخص"
                            alpineReport.currentProgress >= 1.0f -> "پنجره سپری شده"
                            alpineReport.currentProgress <= 0.0f -> "پنجره پیش‌رو"
                            else -> "\u200E${PersianDateHelper.formatToPersianDigits((alpineReport.currentProgress * 100).toInt())}% طی شده"
                        },
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = alpineColor
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 24h Alpine Window day timeline bar
                val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(100))
                    ) {
                        val w = size.width
                        val h = size.height
                        val segmentWidth = w / 240f
                        
                        val aStart = alpineStartLocal
                        val aEnd = alpineEndLocal
                        val sEnd = sunsetLocal
                        for (i in 0 until 240) {
                            val hourVal = i * 0.1
                            val color = when {
                                !hasAlpineWindow || aStart == null || aEnd == null || sEnd == null -> {
                                    if (isDark) Color(0xFF1E293B) else Color(0xFF94A3B8)
                                }
                                aStart != null && aEnd != null &&
                                    isHourInInterval(hourVal, aStart, aEnd) -> {
                                    alpineSafeColor // Alpine Safe Window
                                }
                                aEnd != null && sEnd != null &&
                                    isHourInInterval(hourVal, aEnd, (sEnd + 1.0) % 24.0) -> {
                                    alpineDangerColor // Critical Danger (after turnaround)
                                }
                                aStart != null &&
                                    isHourInInterval(hourVal, (aStart - 1.5 + 24.0) % 24.0, aStart) -> {
                                    alpineCautionColor // Pre-Alpine Prep
                                }
                                else -> {
                                    if (isDark) Color(0xFF1E293B) else Color(0xFF94A3B8) // Deep Night / Rest
                                }
                            }
                            val x = if (isRtl) {
                                w - (i + 1) * segmentWidth
                            } else {
                                i * segmentWidth
                            }
                            drawRect(
                                color = color,
                                topLeft = Offset(x, 0f),
                                size = Size(segmentWidth + 0.5f, h)
                            )
                        }
                    }

                    // Dynamic live hour pin indicator
                    val ratio = (currentHourLocal / 24f).coerceIn(0f, 1f)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (ratio > 0.001f) {
                            Spacer(modifier = Modifier.weight(ratio))
                        }
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(RoundedCornerShape(100))
                                .background(Color.White)
                                .border(3.5.dp, getAccentColor(), RoundedCornerShape(100)),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(4.dp)
                                    .clip(RoundedCornerShape(100))
                                    .background(getAccentColor())
                            )
                        }
                        if (ratio < 0.999f) {
                            Spacer(modifier = Modifier.weight(1f - ratio))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Key Milestones below the timeline
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "آماده‌سازی (قبل طلوع)",
                        fontSize = 8.5.sp,
                        color = textSecondary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "آغاز بازه: $alpineStartPersian",
                        fontSize = 8.5.sp,
                        color = alpineSafeColor,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "سررسید فرود: $alpineEndPersian",
                        fontSize = 8.5.sp,
                        color = alpineDangerColor,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Small legend keys
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(modifier = Modifier.size(6.dp).clip(RoundedCornerShape(100)).background(if (isDark) Color(0xFF1E293B) else Color(0xFF94A3B8)))
                        Text("استراحت/شب", fontSize = 7.5.sp, color = textSecondary, fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(modifier = Modifier.size(6.dp).clip(RoundedCornerShape(100)).background(alpineCautionColor))
                        Text("آماده‌سازی", fontSize = 7.5.sp, color = textSecondary, fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(modifier = Modifier.size(6.dp).clip(RoundedCornerShape(100)).background(alpineSafeColor))
                        Text("پنجره آلپاین (صعود ایمن)", fontSize = 7.5.sp, color = textSecondary, fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(modifier = Modifier.size(6.dp).clip(RoundedCornerShape(100)).background(alpineDangerColor))
                        Text("خطر/فرود اضطراری", fontSize = 7.5.sp, color = textSecondary, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Dynamic alert message box with situational coloring (Green/Amber/Red)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(alpineTone.container, RoundedCornerShape(12.dp))
                    .border(1.dp, alpineTone.border, RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = alpineReport.icon,
                        contentDescription = null,
                        tint = alpineColor,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "سیستم توصیه ایمنی آلپاین (تلفیق زنده):",
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = alpineColor
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = alpineReport.message,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = textPrimary,
                            lineHeight = 15.sp
                        )
                    }
                }
            }
        } 
    }
}
}
}







/**
 * Single lock contract shared by hourly cards, the analyst cockpit and
 * selection reset: free users can open only the current hour and next five
 * hours of today; past hours and +6 onward are locked.
 */
internal fun isHourLocked(index: Int, currentHourIdx: Int, isPremium: Boolean): Boolean =
    !isPremium && currentHourIdx >= 0 &&
        (index < currentHourIdx || (index - currentHourIdx) >= 6)

data class CompiledHourlyItem(
    val id: String,
    val index: Int,
    val hourPersian: String,
    val weatherCode: Int,
    val tempVal: Double,
    val tempPersian: String,
    val apparentTempVal: Double,
    val apparentTempPersian: String,
    val relativeHumidityVal: Int?,
    val relativeHumidityPersian: String,
    val windSpeedVal: Double,
    val windSpeedPersian: String,
    val windSpeed10mVal: Double = windSpeedVal,
    val windGustsVal: Double,
    val windGustsPersian: String,
    val prob: Int?,
    val probPersian: String,
    val precipitationMm: Double,
    val precipitationPersian: String,
    val cloudCoverVal: Int,
    val cloudCoverPersian: String,
    val visibilityMeters: Double,
    val visibilityPersian: String,
    val freezingLevelMeters: Double,
    val freezingLevelPersian: String,
    val uvIndexVal: Double?,
    val uvIndexPersian: String,
    val windDirectionVal: Double? = null,
    val windDirectionPersian: String = "نامشخص",
    val pressureVal: Double? = null,
    val pressurePersian: String = "نامشخص",
    val isDay: Int? = null,
    val frostbiteWarning: String? = null,
    val suddenChangeWarning: String? = null
)

data class HourlyRiskLevels(
    val wind: RiskLevel? = null,
    val gust: RiskLevel? = null,
    val temperature: RiskLevel? = null,
    val apparent: RiskLevel? = null,
    val precipitation: RiskLevel? = null,
    val snowfall: RiskLevel? = null,
    val visibility: RiskLevel? = null,
    val humidity: RiskLevel? = null,
    val freezing: RiskLevel? = null,
    val uv: RiskLevel? = null,
    val cape: RiskLevel? = null,
    val thunder: RiskLevel? = null,
    val pressure: RiskLevel? = null,
    val isFreezingRain: Boolean = false,
    val criticalObservationsComplete: Boolean = true
) {
    /**
     * Worst condition within this hour. Known hazards stay visible, but a
     * calm summary is only certified [RiskLevel.SAFE] when the critical
     * observations needed to judge the hour are actually present.
     */
    val overall: RiskLevel?
        get() {
            val worst = RiskAggregation.worstOf(
                wind, gust, temperature, apparent, precipitation, snowfall,
                visibility, humidity, freezing, uv, cape, thunder, pressure
            ) ?: return null
            return when {
                worst != RiskLevel.SAFE -> worst
                criticalObservationsComplete -> RiskLevel.SAFE
                else -> null
            }
        }
}

/**
 * Evaluates every hourly metric through [RiskPolicy] so hourly cards and the
 * analyst cockpit can never drift from the shared thresholds. Nullable inputs
 * preserve missing/corrupt observations as unknown instead of coercing them
 * into calm defaults; [HourlyRiskLevels.overall] refuses to certify SAFE from
 * incomplete critical observations.
 */
internal fun evaluateHourlyRisks(
    tempC: Double?,
    apparentC: Double?,
    windSpeedKmh: Double?,
    windGustKmh: Double?,
    altitudeM: Int,
    humidityPct: Double?,
    precipitationMm: Double?,
    precipProbabilityPct: Int?,
    snowfallCm: Double?,
    visibilityMeters: Double?,
    cloudCoverPct: Double?,
    freezingLevelM: Double?,
    uvIndex: Double?,
    isNight: Boolean,
    capeJKg: Double?,
    weatherCode: Int?,
    pressureHpa: Double?
): HourlyRiskLevels {
    val validTemp = tempC?.takeIf { it.isFinite() && it >= -90.0 && it <= 60.0 }
    val validApparent = apparentC?.takeIf { it.isFinite() && it >= -90.0 && it <= 60.0 }
    val validWind = MountaineeringHelper.normalizeWindSpeedOrNull(windSpeedKmh, "km/h")
    val validGust = MountaineeringHelper.normalizeWindSpeedOrNull(windGustKmh, "km/h")
    val validHumidity = humidityPct?.takeIf { it.isFinite() && it >= 0.0 && it <= 100.0 }
    val validProb = MountaineeringHelper.sanitizeProbabilityPercentOrNull(precipProbabilityPct)
    val validPrecip = precipitationMm?.takeIf { it.isFinite() && it >= 0.0 && it <= 500.0 }
    val validSnow = snowfallCm?.takeIf { it.isFinite() && it >= 0.0 && it <= 500.0 }
    val validCode = weatherCode?.takeIf { it in 0..99 }
    val vis = visibilityMeters?.takeIf { it.isFinite() && it >= 0.0 }
    val cloud = MountaineeringHelper.sanitizeCloudCover(cloudCoverPct)
    val freezing = MountaineeringHelper.validFreezingLevelMeters(freezingLevelM)

    // Wet-bulb phase is only computed from valid observations; a missing
    // humidity observation falls back to the dry-bulb temperature while a
    // corrupt humidity observation leaves the phase unknown.
    val phaseTemp: Double? = when {
        validTemp == null -> null
        humidityPct == null -> validTemp
        validHumidity != null -> MountaineeringHelper.wetBulbTemp(validTemp, validHumidity)
        else -> null
    }

    val precipCorrupt = precipitationMm != null && validPrecip == null
    val snowCorrupt = snowfallCm != null && validSnow == null
    val effectiveSnowfallCm: Double? = when {
        snowCorrupt -> null
        validSnow != null && validSnow > 0.0 -> validSnow
        validSnow != null && validSnow == 0.0 -> when {
            precipCorrupt -> null
            validPrecip == null -> 0.0
            validPrecip == 0.0 -> 0.0
            phaseTemp == null -> null
            phaseTemp <= 0.5 -> validPrecip * 0.8
            else -> 0.0
        }
        // Missing snowfall observation: only liquid-equivalent fallback when
        // precipitation and the phase temperature are both known.
        else -> when {
            precipCorrupt -> null
            validPrecip == null -> null
            validPrecip == 0.0 -> 0.0
            phaseTemp == null -> null
            phaseTemp <= 0.5 -> validPrecip * 0.8
            else -> 0.0
        }
    }

    val isFreezingRain = (validCode != null && validCode in setOf(56, 57, 66, 67)) ||
        (phaseTemp != null && phaseTemp <= 0.5 &&
            validTemp != null && validTemp in -2.5..1.8 &&
            validPrecip != null && validPrecip > 0.1 &&
            effectiveSnowfallCm != null && effectiveSnowfallCm < 0.2)

    val probabilityWarning: RiskLevel? = validProb?.let { prob ->
        val level = RiskPolicy.precipitation(
            probabilityPct = prob,
            amountMm = 0.0,
            isFreezingRain = false,
            period = RiskPolicy.Period.HOURLY,
            humidityPct = null
        )
        if (level != RiskLevel.SAFE) level else null
    }

    val precipitationRisk: RiskLevel? = when {
        isFreezingRain -> RiskLevel.DANGER
        validPrecip != null -> {
            val computed = RiskPolicy.precipitation(
                probabilityPct = validProb,
                amountMm = validPrecip,
                isFreezingRain = false,
                period = RiskPolicy.Period.HOURLY,
                humidityPct = validHumidity
            )
            when {
                computed != RiskLevel.SAFE -> computed
                // A corrupt non-null probability cannot certify SAFE.
                precipProbabilityPct != null && validProb == null -> null
                else -> computed
            }
        }
        // Missing/corrupt amount: probability can still raise a warning, but
        // a low/absent probability cannot certify a safe hour.
        precipProbabilityPct != null && validProb == null -> null
        else -> probabilityWarning
    }

    val snowfallRisk = RiskPolicy.snowfallOrNull(effectiveSnowfallCm, RiskPolicy.Period.HOURLY)
    val humidityRisk: RiskLevel? = when {
        humidityPct == null -> RiskPolicy.humidity(null, vis, cloud)
        validHumidity == null -> null
        else -> RiskPolicy.humidity(validHumidity, vis, cloud)
    }
    val windRisk = if (validWind != null && validGust != null) {
        RiskPolicy.windOrNull(validWind, validGust, altitudeM)
    } else null
    val gustRisk = RiskPolicy.windGustOrNull(windGustKmh, altitudeM)
    val temperatureRisk =
        if (validTemp != null && validApparent != null) RiskPolicy.temperature(validTemp, validApparent) else null
    val apparentRisk = RiskPolicy.apparentOrNull(apparentC)
    val visibilityRisk = RiskPolicy.visibility(vis, cloud)
    val freezingRisk = RiskPolicy.freezingLevel(freezing, altitudeM)
    val uvRisk = if (isNight) {
        RiskPolicy.uv(0.0, isNight = true)
    } else {
        RiskPolicy.uvOrNull(uvIndex, isNight = false)
    }
    val capeRisk = RiskPolicy.capeOrNull(capeJKg)
    val thunderRisk = RiskPolicy.thunderOrNull(weatherCode)
    val pressureRisk = MountaineeringHelper.validPressureHpa(pressureHpa)
        ?.let { RiskPolicy.pressureAtAltitude(it, altitudeM) }

    val criticalComplete = validTemp != null && validApparent != null &&
        validWind != null && validGust != null &&
        validCode != null &&
        precipitationRisk != null && snowfallRisk != null &&
        uvRisk != null && capeRisk != null && thunderRisk != null

    return HourlyRiskLevels(
        wind = windRisk,
        gust = gustRisk,
        temperature = temperatureRisk,
        apparent = apparentRisk,
        precipitation = precipitationRisk,
        snowfall = snowfallRisk,
        visibility = visibilityRisk,
        humidity = humidityRisk,
        freezing = freezingRisk,
        uv = uvRisk,
        cape = capeRisk,
        thunder = thunderRisk,
        pressure = pressureRisk,
        isFreezingRain = isFreezingRain,
        criticalObservationsComplete = criticalComplete
    )
}

private fun hourlyRiskLabelsAt(levels: HourlyRiskLevels, level: RiskLevel): String {
    val labels = mutableListOf<String>()
    if (levels.wind == level || levels.gust == level) labels.add("باد/تندباد")
    if (levels.temperature == level || levels.apparent == level) labels.add("دما/سوزباد")
    if (levels.precipitation == level) labels.add("بارش")
    if (levels.snowfall == level) labels.add("برف تازه")
    if (levels.visibility == level) labels.add("دید/ابر")
    if (levels.humidity == level) labels.add("رطوبت/مه")
    if (levels.freezing == level) labels.add("تراز انجماد")
    if (levels.uv == level) labels.add("UV")
    if (levels.cape == level) labels.add("CAPE")
    if (levels.thunder == level) labels.add("رعدوبرق")
    if (levels.pressure == level) labels.add("افت فشار")
    return labels.joinToString("، ")
}

private fun hourlyRiskLabel(level: RiskLevel): String = when (level) {
    RiskLevel.DANGER -> "بحرانی"
    RiskLevel.CAUTION -> "نیازمند احتیاط"
    RiskLevel.SAFE -> "ایمن"
}

data class DailyRiskLevels(
    val wind: RiskLevel?,
    val gust: RiskLevel?,
    val temperature: RiskLevel?,
    val apparent: RiskLevel?,
    val precipitation: RiskLevel?,
    val snowfall: RiskLevel?,
    val uv: RiskLevel?,
    val thunder: RiskLevel?,
    val visibility: RiskLevel? = null,
    val humidity: RiskLevel? = null,
    val freezing: RiskLevel? = null,
    val cape: RiskLevel? = null,
    val pressure: RiskLevel? = null,
    val isFreezingRain: Boolean = false,
    val criticalObservationsComplete: Boolean = true
) {
    /**
     * Worst condition within this day; unknown (`null`) metrics are ignored.
     * A calm day is only certified [RiskLevel.SAFE] when the critical
     * observations needed to judge it are all present and valid.
     */
    val overall: RiskLevel?
        get() {
            val worst = RiskAggregation.worstOf(
                wind, gust, temperature, apparent, precipitation, snowfall,
                visibility, humidity, freezing, uv, cape, thunder, pressure
            ) ?: return null
            return when {
                worst != RiskLevel.SAFE -> worst
                criticalObservationsComplete -> RiskLevel.SAFE
                else -> null
            }
        }
}

/** Shared snow-phase temperature: uses wet-bulb only with valid humidity. */
internal fun resolveDailySnowPhaseTemp(
    tempMinC: Double?,
    humidityPct: Double?
): Double? {
    val temp = tempMinC?.takeIf { it.isFinite() && it >= -90.0 && it <= 60.0 } ?: return null
    val humidity = MountaineeringHelper.sanitizeHumidityOrNull(humidityPct)
    return if (humidity != null) MountaineeringHelper.wetBulbTemp(temp, humidity) else temp
}

/**
 * Evaluates the daily summary values (min/max temperature, wind maxima,
 * accumulated rain/snow, peak probability/UV and representative weather code)
 * through [RiskPolicy]. Hourly-level risks are merged separately.
 */
internal fun evaluateDailyRisks(
    tempMaxC: Double?,
    tempMinC: Double?,
    apparentMinC: Double?,
    apparentMaxC: Double?,
    windSpeedMaxKmh: Double?,
    windGustMaxKmh: Double?,
    altitudeM: Int,
    precipitationProbabilityMaxPct: Int?,
    precipitationSumMm: Double?,
    snowfallSumCm: Double?,
    weatherCode: Int?,
    uvIndex: Double?,
    humidityPct: Double? = null
): DailyRiskLevels {
    val validProb = MountaineeringHelper.sanitizeProbabilityPercentOrNull(precipitationProbabilityMaxPct)
    val validPrecipMm = precipitationSumMm?.takeIf { it.isFinite() && it >= 0.0 && it <= 500.0 }
    val validSnowCm = snowfallSumCm?.takeIf { it.isFinite() && it >= 0.0 && it <= 500.0 }
    val precipCorrupt = precipitationSumMm != null && validPrecipMm == null
    val snowCorrupt = snowfallSumCm != null && validSnowCm == null
    val validTempMin = tempMinC?.takeIf { it.isFinite() && it >= -90.0 && it <= 60.0 }
    val validTempMax = tempMaxC?.takeIf { it.isFinite() && it >= -90.0 && it <= 60.0 }
    val validApparentMin = apparentMinC?.takeIf { it.isFinite() && it >= -90.0 && it <= 60.0 }
    val validApparentMax = apparentMaxC?.takeIf { it.isFinite() && it >= -90.0 && it <= 60.0 }
    val validWindMax = windSpeedMaxKmh?.takeIf { it.isFinite() && it >= 0.0 && it <= 350.0 }
    val validGustMax = windGustMaxKmh?.takeIf { it.isFinite() && it >= 0.0 && it <= 350.0 }
    val phaseTempC = resolveDailySnowPhaseTemp(validTempMin, humidityPct)
    val effectiveSnowfallCm: Double? = when {
        snowCorrupt -> null
        validSnowCm != null && validSnowCm > 0.0 -> validSnowCm
        validSnowCm != null && validSnowCm == 0.0 -> when {
            precipCorrupt -> null
            validPrecipMm == null -> 0.0
            validPrecipMm == 0.0 -> 0.0
            phaseTempC == null -> null
            phaseTempC <= 0.5 -> validPrecipMm * 0.8
            else -> 0.0
        }
        else -> when {
            precipCorrupt -> null
            validPrecipMm == null -> null
            validPrecipMm == 0.0 -> 0.0
            phaseTempC == null -> null
            phaseTempC <= 0.5 -> validPrecipMm * 0.8
            else -> 0.0
        }
    }
    val validWeatherCode = weatherCode?.takeIf { it in 0..99 }
    val isFreezingRain = validWeatherCode in setOf(56, 57, 66, 67)
    val temperatureCandidates = buildList {
        listOfNotNull(validTempMin, validTempMax).forEach { airC ->
            add(RiskPolicy.coldAirOrNull(airC))
            add(RiskPolicy.heatAirOrNull(airC))
        }
        listOfNotNull(validApparentMin, validApparentMax).forEach { apparentC ->
            add(RiskPolicy.coldApparentOrNull(apparentC))
            add(RiskPolicy.heatApparentOrNull(apparentC))
        }
    }
    val apparentCandidates = listOfNotNull(validApparentMin, validApparentMax).flatMap { apparentC ->
        listOf(RiskPolicy.coldApparentOrNull(apparentC), RiskPolicy.heatApparentOrNull(apparentC))
    }
    val precipitationRisk: RiskLevel? = if (isFreezingRain) {
        RiskLevel.DANGER
    } else {
        RiskPolicy.precipitationOrNull(
            probabilityPct = precipitationProbabilityMaxPct,
            amountMm = precipitationSumMm,
            isFreezingRain = false,
            period = RiskPolicy.Period.DAILY
        )
    }
    val snowfallRisk = RiskPolicy.snowfallOrNull(effectiveSnowfallCm, RiskPolicy.Period.DAILY)
    val uvRisk = RiskPolicy.uvOrNull(uvIndex, isNight = false)
    val windRisk = RiskPolicy.windOrNull(validWindMax, validGustMax, altitudeM)
    val gustRisk = RiskPolicy.windGustOrNull(validGustMax, altitudeM)
    val criticalComplete = validTempMin != null && validTempMax != null &&
        validApparentMin != null && validApparentMax != null &&
        validWindMax != null && validGustMax != null &&
        validProb != null && validPrecipMm != null && validSnowCm != null &&
        validWeatherCode != null && uvRisk != null
    return DailyRiskLevels(
        wind = windRisk,
        gust = gustRisk,
        temperature = RiskAggregation.worstOf(temperatureCandidates),
        apparent = RiskAggregation.worstOf(apparentCandidates),
        precipitation = precipitationRisk,
        snowfall = snowfallRisk,
        uv = uvRisk,
        thunder = RiskPolicy.thunderOrNull(weatherCode),
        isFreezingRain = isFreezingRain,
        criticalObservationsComplete = criticalComplete
    )
}

internal fun HourlyRiskLevels.asDailyRiskLevels(): DailyRiskLevels = DailyRiskLevels(
    wind = wind,
    gust = gust,
    temperature = temperature,
    apparent = apparent,
    precipitation = precipitation,
    snowfall = snowfall,
    uv = uv,
    thunder = thunder,
    visibility = visibility,
    humidity = humidity,
    freezing = freezing,
    cape = cape,
    pressure = pressure,
    isFreezingRain = isFreezingRain,
    criticalObservationsComplete = criticalObservationsComplete
)

/** Merges two daily risk summaries, keeping the worst value of each metric. */
internal fun mergeDailyRisks(a: DailyRiskLevels, b: DailyRiskLevels): DailyRiskLevels = DailyRiskLevels(
    wind = maxNullableRiskLevel(a.wind, b.wind),
    gust = maxNullableRiskLevel(a.gust, b.gust),
    temperature = maxNullableRiskLevel(a.temperature, b.temperature),
    apparent = maxNullableRiskLevel(a.apparent, b.apparent),
    precipitation = maxNullableRiskLevel(a.precipitation, b.precipitation),
    snowfall = maxNullableRiskLevel(a.snowfall, b.snowfall),
    uv = RiskAggregation.worstOf(a.uv, b.uv),
    thunder = maxNullableRiskLevel(a.thunder, b.thunder),
    visibility = RiskAggregation.worstOf(a.visibility, b.visibility),
    humidity = RiskAggregation.worstOf(a.humidity, b.humidity),
    freezing = RiskAggregation.worstOf(a.freezing, b.freezing),
    cape = RiskAggregation.worstOf(a.cape, b.cape),
    pressure = RiskAggregation.worstOf(a.pressure, b.pressure),
    isFreezingRain = a.isFreezingRain || b.isFreezingRain,
    criticalObservationsComplete = a.criticalObservationsComplete && b.criticalObservationsComplete
)

/** Adds one hour's central risk evaluation into a daily accumulator. */
internal fun mergeDailyRisk(daily: DailyRiskLevels, hour: HourlyRiskLevels): DailyRiskLevels =
    mergeDailyRisks(daily, hour.asDailyRiskLevels())

private fun maxNullableRiskLevel(a: RiskLevel?, b: RiskLevel?): RiskLevel? =
    RiskAggregation.worstOf(a, b)

private fun dailyRiskLabelsAt(levels: DailyRiskLevels, level: RiskLevel): String {
    val labels = mutableListOf<String>()
    if (levels.wind == level || levels.gust == level) labels.add("باد/تندباد")
    if (levels.temperature == level || levels.apparent == level) labels.add("دما/سوزباد")
    if (levels.precipitation == level) labels.add("بارش")
    if (levels.snowfall == level) labels.add("برف تازه")
    if (levels.visibility == level) labels.add("دید/ابر")
    if (levels.humidity == level) labels.add("رطوبت/مه")
    if (levels.freezing == level) labels.add("تراز انجماد")
    if (levels.uv == level) labels.add("UV")
    if (levels.cape == level) labels.add("CAPE")
    if (levels.thunder == level) labels.add("رعدوبرق")
    if (levels.pressure == level) labels.add("افت فشار")
    return labels.joinToString("، ")
}

private fun dailyRiskLabel(level: RiskLevel): String = when (level) {
    RiskLevel.DANGER -> "بحرانی"
    RiskLevel.CAUTION -> "نیازمند احتیاط"
    RiskLevel.SAFE -> "ایمن"
}

private fun safetyStatusOf(level: RiskLevel): com.example.ui.util.SafetyStatus = when (level) {
    RiskLevel.DANGER -> com.example.ui.util.SafetyStatus.RED
    RiskLevel.CAUTION -> com.example.ui.util.SafetyStatus.YELLOW
    RiskLevel.SAFE -> com.example.ui.util.SafetyStatus.GREEN
}

data class HourlySafetyReport(
    val status: String,
    val advice: String,
    val message: String,
    val riskLevel: RiskLevel,
    val risks: HourlyRiskLevels
)

data class MetricStatus(
    val bg: Color,
    val border: BorderStroke,
    val tint: Color
)

fun getMetricStatus(
    level: RiskLevel?,
    isDark: Boolean
): MetricStatus {
    val tone = RiskPalette.tone(level, isDark)
    val borderWidth = when (level) {
        RiskLevel.DANGER -> 1.5.dp
        RiskLevel.CAUTION -> 1.2.dp
        else -> 1.dp
    }
    return MetricStatus(
        bg = tone.container,
        border = BorderStroke(borderWidth, tone.border),
        tint = tone.tint
    )
}

fun getHourlySafetyReport(
    item: CompiledHourlyItem, 
    hourly: com.example.data.remote.HourlyData, 
    altitude: Int, 
    mountain: com.example.data.local.MountainEntity,
    offsetHours: Double,
    minutely15: com.example.data.remote.Minutely15Data? = null,
    units: com.example.data.remote.WeatherUnits? = null,
    daily: com.example.data.remote.DailyData? = null,
    isCurrentHour: Boolean = false
): HourlySafetyReport {
    val adjPressure = MountaineeringHelper.validPressureHpa(item.pressureVal)
    val humidityDouble = MountaineeringHelper.sanitizeHumidityOrNull(
        item.relativeHumidityVal?.toDouble()
    )
    val tempVal = item.tempVal.takeIf { it.isFinite() && it >= -90.0 && it <= 60.0 }
    val apparentVal = item.apparentTempVal.takeIf { it.isFinite() && it >= -90.0 && it <= 60.0 }
    val wind80Val = item.windSpeedVal.takeIf { it.isFinite() && it >= 0.0 && it <= 350.0 }
    val wind10Val = item.windSpeed10mVal.takeIf { it.isFinite() && it >= 0.0 && it <= 350.0 }
    val gustVal = item.windGustsVal.takeIf { it.isFinite() && it >= 0.0 && it <= 350.0 }
    val precipVal = item.precipitationMm.takeIf { it.isFinite() && it >= 0.0 && it <= 500.0 }
    val probVal = MountaineeringHelper.sanitizeProbabilityPercentOrNull(item.prob)
    val cloudVal = item.cloudCoverVal.takeIf { it in 0..100 }?.toDouble()
    val visibilityVal = item.visibilityMeters.takeIf { it.isFinite() && it >= 0.0 }
    val freezingVal = MountaineeringHelper.validFreezingLevelMeters(item.freezingLevelMeters)
    val weatherCodeVal = item.weatherCode.takeIf { it in 0..99 }
    val windDirectionVal = item.windDirectionVal?.takeIf { it.isFinite() }
    val dewPointVal = if (tempVal != null && humidityDouble != null) {
        com.example.ui.util.MountaineeringHelper.calculateDewPoint(tempVal, humidityDouble)
    } else null
    val tempUnit = units?.temperature2m ?: "°C"
    val windUnit = units?.windSpeed10m ?: "km/h"
    val wind80Unit = units?.windSpeed80m ?: windUnit
    val gustUnit = units?.windGusts10m ?: windUnit
    val precipUnit = units?.precipitation ?: "mm"
    val snowUnit = units?.snowfall ?: "cm"
    val snowfallVal = com.example.ui.util.MountaineeringHelper.normalizeSnowfallCmOrNull(
        hourly.snowfall?.getOrNull(item.index),
        snowUnit
    )
    val capeVal = MountaineeringHelper.sanitizeCapeOrNull(hourly.cape?.getOrNull(item.index))
    val hourlyRisks = evaluateHourlyRisks(
        tempC = tempVal,
        apparentC = apparentVal,
        windSpeedKmh = wind80Val,
        windGustKmh = gustVal,
        altitudeM = altitude,
        humidityPct = humidityDouble,
        precipitationMm = precipVal,
        precipProbabilityPct = probVal,
        snowfallCm = snowfallVal,
        visibilityMeters = visibilityVal,
        cloudCoverPct = cloudVal,
        freezingLevelM = freezingVal,
        uvIndex = item.uvIndexVal,
        isNight = item.isDay == 0,
        capeJKg = capeVal,
        weatherCode = weatherCodeVal,
        pressureHpa = adjPressure
    )
    
    val simulatedCurrent = com.example.data.remote.CurrentWeather(
        time = item.id,
        // Missing/corrupt primitive observations stay explicit NaN/UNKNOWN
        // sentinels; nullable fields stay null instead of friendly defaults.
        temperature2m = tempVal ?: Double.NaN,
        relativeHumidity2m = humidityDouble,
        apparentTemperature = apparentVal,
        precipitation = precipVal,
        snowfall = snowfallVal,
        weatherCode = WeatherCodeHelper.normalizeWeatherCode(weatherCodeVal),
        windSpeed10m = wind10Val ?: Double.NaN,
        windDirection10m = windDirectionVal,
        windSpeed80m = wind80Val,
        windDirection80m = windDirectionVal,
        surfacePressure = adjPressure,
        pressureMsl = MountaineeringHelper.validPressureHpa(hourly.pressureMsl?.getOrNull(item.index)),
        freezingLevelHeight = freezingVal,
        windGusts10m = gustVal,
        visibility = visibilityVal,
        cloudCover = cloudVal,
        cloudCoverLow = MountaineeringHelper.sanitizeCloudCover(hourly.cloudCoverLow?.getOrNull(item.index)),
        cloudCoverMid = MountaineeringHelper.sanitizeCloudCover(hourly.cloudCoverMid?.getOrNull(item.index)),
        cloudCoverHigh = MountaineeringHelper.sanitizeCloudCover(hourly.cloudCoverHigh?.getOrNull(item.index)),
        soilTemperature0cm = hourly.soilTemperature0cm?.getOrNull(item.index)
            ?.takeIf { it.isFinite() },
        isDay = item.isDay,
        dewPoint2m = dewPointVal,
        cape = capeVal,
        snowDepth = hourly.snowDepth?.getOrNull(item.index)
            ?.takeIf { it.isFinite() && it >= 0.0 }
    )

    // CompiledHourlyItem fields are normalized metric values; evaluateSafety
    // expects current fields in the response's source units (while hourly and
    // daily arrays also remain source units). Convert once to source units so
    // imperial responses are never double-converted.
    val sourceSimulatedCurrent = simulatedCurrent.copy(
        temperature2m = tempVal?.let { MountaineeringHelper.temperatureFromC(it, tempUnit) } ?: Double.NaN,
        apparentTemperature = apparentVal?.let { MountaineeringHelper.temperatureFromC(it, tempUnit) },
        dewPoint2m = dewPointVal?.let { MountaineeringHelper.temperatureFromC(it, tempUnit) },
        precipitation = precipVal?.let { MountaineeringHelper.precipitationFromMm(it, precipUnit) },
        snowfall = snowfallVal?.let { MountaineeringHelper.snowfallFromCm(it, snowUnit) },
        windSpeed10m = wind10Val?.let { MountaineeringHelper.windSpeedFromKmh(it, windUnit) } ?: Double.NaN,
        windSpeed80m = wind80Val?.let { MountaineeringHelper.windSpeedFromKmh(it, wind80Unit) },
        windGusts10m = gustVal?.let { MountaineeringHelper.windSpeedFromKmh(it, gustUnit) }
    )

    val report = com.example.ui.util.MountaineeringHelper.evaluateSafety(
        current = sourceSimulatedCurrent,
        hourly = hourly,
        daily = daily,
        altitudeOverride = altitude,
        hourIndexOverride = item.index,
        slopeAngle = mountain.slopeAngle,
        aspect = mountain.aspect,
        offsetHours = offsetHours,
        minutely15 = minutely15.takeIf { isCurrentHour },
        useMinutely15 = isCurrentHour,
        summitElevation = mountain.altitude.toDouble(),
        baseElevation = (mountain.altitude - 1500.0).coerceAtLeast(1000.0),
        units = units,
        latitude = mountain.latitude,
        longitude = mountain.longitude
    )

    val engineLevel = RiskAggregation.of(report.status)
    val centralOverall = hourlyRisks.overall
    // If the engine found no proven hazard but critical hourly observations
    // are missing/corrupt, never certify the slot as SAFE. HourlySafetyReport
    // keeps a non-null RiskLevel for API compatibility, so an explicit unknown
    // CAUTION state is reported instead of green.
    val incompleteUnknown = centralOverall == null && engineLevel == RiskLevel.SAFE
    val finalLevel = if (incompleteUnknown) {
        RiskLevel.CAUTION
    } else {
        RiskAggregation.combine(report.status, listOf(centralOverall))
    }

    val statusStr = if (incompleteUnknown) {
        "داده ناقص / وضعیت نامشخص"
    } else when (finalLevel) {
        RiskLevel.DANGER -> "بحرانی و پرخطر"
        RiskLevel.CAUTION -> "نیازمند احتیاط شدید"
        RiskLevel.SAFE -> "ایمن و مساعد"
    }

    val adviceStr = if (incompleteUnknown) {
        "احتیاط؛ داده‌های حیاتی کامل نیست"
    } else when (finalLevel) {
        RiskLevel.DANGER -> "کنسلی صعود و فرود فوری"
        RiskLevel.CAUTION -> "صعود فنی با تجهیزات کامل"
        RiskLevel.SAFE -> "پنجره طلایی صعود باز است"
    }

    val centralWorse = !incompleteUnknown && finalLevel.severity > engineLevel.severity
    val centralReason = if (centralWorse) hourlyRiskLabelsAt(hourlyRisks, finalLevel) else ""
    val messageStr = when {
        incompleteUnknown ->
            "داده‌های حیاتی این ساعت ناقص یا نامعتبر است؛ ارزیابی ریسک نامشخص است.\n${report.description}"
        centralWorse && centralReason.isNotEmpty() ->
            "تحلیل مرکزی: $centralReason در سطح ${hourlyRiskLabel(finalLevel)} قرار دارد.\n${report.description}"
        else -> report.description
    }

    return HourlySafetyReport(
        status = statusStr,
        advice = adviceStr,
        message = messageStr,
        riskLevel = finalLevel,
        risks = hourlyRisks
    )
}

@Composable
fun GoldenWindowSection(
    viewModel: WeatherViewModel,
    hourly: com.example.data.remote.HourlyData?,
    daily: com.example.data.remote.DailyData?,
    altitude: Int,
    mountain: com.example.data.local.MountainEntity,
    selectedDaysCount: Int,
    onDaysCountChanged: (Int) -> Unit,
    units: com.example.data.remote.WeatherUnits? = null,
    apiUtcOffsetSeconds: Int? = null,
    minuteTick: Long = 0L
) {
    val isDark = MaterialTheme.colorScheme.background.isDark
    val isPremium by viewModel.isPremium.collectAsStateWithLifecycle()
    val effectiveDaysCount = remember(selectedDaysCount, isPremium) {
        resolveEffectiveGoldenWindowDays(selectedDaysCount, isPremium)
    }

    val peakOffsetHours = remember(mountain, apiUtcOffsetSeconds) {
        // زنجیرهی آفست استاندارد — متادیتای DST-aware پاسخ Open-Meteo اولویت دارد
        com.example.ui.util.AstronomicalCalculator.resolvePeakOffset(
            apiUtcOffsetSeconds = apiUtcOffsetSeconds,
            name = mountain.name,
            latitude = mountain.latitude,
            longitude = mountain.longitude
        )
    }

    // Shared minute clock (passed from HomeScreenContent) — replaces the
    // per-card timer; at most one re-evaluation per real minute.
    val statsTick = minuteTick

    val mountainLocalCalendar = remember(peakOffsetHours, statsTick) {
        val offsetMillis = (peakOffsetHours * 3600 * 1000).toLong()
        val localTimeMillis = System.currentTimeMillis() + offsetMillis
        java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = localTimeMillis
        }
    }

    val todayDateStr = remember(mountainLocalCalendar) {
        val yr = mountainLocalCalendar.get(java.util.Calendar.YEAR)
        val mn = mountainLocalCalendar.get(java.util.Calendar.MONTH) + 1
        val dy = mountainLocalCalendar.get(java.util.Calendar.DAY_OF_MONTH)
        String.format(java.util.Locale.US, "%04d-%02d-%02d", yr, mn, dy)
    }

    val currentHourIdx = remember(hourly, mountain, peakOffsetHours, statsTick) {
        if (hourly == null || hourly.time.isEmpty()) -1 else {
            val offsetMillis = (peakOffsetHours * 3600 * 1000).toLong()
            val localTimeMillis = System.currentTimeMillis() + offsetMillis
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:00", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            val nowStr = sdf.format(java.util.Date(localTimeMillis))
            val dummyCurrent = com.example.data.remote.CurrentWeather(
                time = nowStr,
                temperature2m = 0.0,
                relativeHumidity2m = 0.0,
                apparentTemperature = 0.0,
                precipitation = 0.0,
                snowfall = 0.0,
                weatherCode = 0,
                windSpeed10m = 0.0,
                windDirection10m = 0.0,
                windSpeed80m = 0.0,
                windDirection80m = 0.0,
                surfacePressure = 0.0,
                freezingLevelHeight = 0.0,
                windGusts10m = 0.0,
                visibility = 0.0,
                cloudCover = 0.0,
                isDay = 1,
                dewPoint2m = 0.0
            )
            com.example.ui.util.MountaineeringHelper.findHourlyIndexForCurrent(dummyCurrent, hourly, peakOffsetHours)
        }
    }

    val currentHourOfDay = remember(mountainLocalCalendar) {
        val hour = mountainLocalCalendar.get(java.util.Calendar.HOUR_OF_DAY)
        val minute = mountainLocalCalendar.get(java.util.Calendar.MINUTE)
        hour + (minute / 60f)
    }

    data class DailyGoldenWindowItem(
        val index: Int,
        val dayLabel: String,
        val dateSubtext: String,
        val windows: List<GoldenWindow>,
        val dateStr: String,
        val hasUsableData: Boolean
    )

    val dailyGoldenItems = remember(hourly, daily, altitude, mountain, currentHourIdx, effectiveDaysCount, todayDateStr, peakOffsetHours, statsTick, units) {
        if (daily == null || hourly == null) emptyList() else {
            val offsetMillis = (peakOffsetHours * 3600 * 1000).toLong()
            val localTimeMillis = System.currentTimeMillis() + offsetMillis
            val calendar = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
                timeInMillis = localTimeMillis
            }
            calendar.add(java.util.Calendar.DAY_OF_YEAR, 1)
            val tomorrowDateStr = String.format(java.util.Locale.US, "%04d-%02d-%02d", calendar.get(java.util.Calendar.YEAR), calendar.get(java.util.Calendar.MONTH) + 1, calendar.get(java.util.Calendar.DAY_OF_MONTH))
            calendar.add(java.util.Calendar.DAY_OF_YEAR, 1)
            val dayAfterTomorrowDateStr = String.format(java.util.Locale.US, "%04d-%02d-%02d", calendar.get(java.util.Calendar.YEAR), calendar.get(java.util.Calendar.MONTH) + 1, calendar.get(java.util.Calendar.DAY_OF_MONTH))

            val validIndices = java.util.ArrayList<Int>()
            for (i in daily.time.indices) {
                val dateStr = daily.time.getOrNull(i) ?: ""
                if (dateStr.isNotEmpty() && dateStr >= todayDateStr) {
                    validIndices.add(i)
                }
            }
            val count = validIndices.size.coerceAtMost(effectiveDaysCount)
            val filteredIndices = validIndices.subList(0, count)
            filteredIndices.mapIndexed { idxInList, i ->
                val dateStr = daily.time.getOrNull(i) ?: ""
                val dName = PersianDateHelper.getPersianDayOfWeek(dateStr)
                val shamsi = PersianDateHelper.getJalaliNumericDateString(dateStr)
                
                val label = when (dateStr) {
                    todayDateStr -> "امروز"
                    tomorrowDateStr -> "فردا"
                    dayAfterTomorrowDateStr -> "پس‌فردا"
                    else -> dName
                }

                // Locate indices of this day inside hourly.time
                val dayStartIdx = hourly.time.indexOfFirst { it.startsWith(dateStr) }
                val dayEndIdx = if (dayStartIdx != -1) {
                    hourly.time.indexOfLast { it.startsWith(dateStr) } + 1
                } else {
                    -1
                }

                val (startI, endI) = if (dayStartIdx != -1 && dayEndIdx != -1) {
                    // For the actual current day, we start from currentHourIdx to only scan future windows
                    val startIdx = if (dateStr == todayDateStr && currentHourIdx >= 0) {
                        maxOf(dayStartIdx, currentHourIdx)
                    } else {
                        dayStartIdx
                    }
                    val endIdx = maxOf(startIdx, dayEndIdx)
                    Pair(startIdx, endIdx)
                } else {
                    // Fallback to index-based logic if index not found
                    resolveFallbackGoldenDayRange(currentHourIdx, idxInList)
                }

                val windows = findGoldenWindows(hourly, altitude, mountain, startIdxParam = startI, endIdxParam = endI, units = units)
                val hasUsableData = hasUsableGoldenWindowData(hourly, startI, endI, units)

                DailyGoldenWindowItem(
                    index = idxInList,
                    dayLabel = label,
                    dateSubtext = shamsi,
                    windows = windows,
                    dateStr = dateStr,
                    hasUsableData = hasUsableData
                )
            }
        }
    }

    val bestDayItem = remember(dailyGoldenItems) {
        dailyGoldenItems.maxByOrNull { it.windows.sumOf { w -> w.durationHours } }
    }

    val hasAnyWindows = remember(dailyGoldenItems) {
        dailyGoldenItems.any { it.windows.isNotEmpty() }
    }

    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp, start = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "پنجره طلایی صعود ایمن",
                    fontWeight = FontWeight.Black,
                    fontSize = 14.sp,
                    color = getTextColor()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val activeElevPersian = remember(altitude) { "\u200E${PersianDateHelper.formatToPersianDigits(altitude)}" }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isDark) Color(0xFF1B2232) else Color(0xFFE3F2FD),
                        border = BorderStroke(1.dp, if (isDark) Color(0xFF3F51B5).copy(alpha = 0.35f) else Color(0xFF90CAF9))
                    ) {
                        Text(
                            text = "تراز صعود: $activeElevPersian متر",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) Color(0xFF90CAF9) else Color(0xFF1565C0),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

        if (hasAnyWindows) {
            val cardBg = if (isDark) Color(0xFF0A1118) else Color(0xFFF0F6FC)
            val borderColor = if (isDark) getAccentColor().copy(alpha = 0.2f) else getAccentColor().copy(alpha = 0.35f)

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, borderColor),
                colors = CardDefaults.cardColors(
                    containerColor = cardBg
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(getAccentColor().copy(alpha = if (isDark) 0.12f else 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = WeatherMetricIcons.Sun,
                                contentDescription = "پنجره طلایی صعود ایمن",
                                tint = getAccentColor(),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            val daysCountPersian = "\u200E" + PersianDateHelper.formatToPersianDigits(effectiveDaysCount)
                            Text(
                                text = "پنجره طلایی صعود ایمن ($daysCountPersian روز آینده)",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Black,
                                color = getTextColor()
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "پیش‌بینی تفکیکی و زمان‌بندی صعود بر اساس شرایط جوی",
                                fontSize = 8.5.sp,
                                color = getTextColor(0.5f),
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Days count selection buttons
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(3, 7, 16).forEach { days ->
                            val isLocked = !isPremium && days > 3
                            val isSelected = effectiveDaysCount == days && !isLocked
                            val label = when (days) {
                                3 -> "۳ روزه"
                                7 -> if (isLocked) "۷ روزه 🔒" else "۷ روزه"
                                else -> if (isLocked) "۱۶ روزه 🔒" else "۱۶ روزه"
                            }
                            val chipBg = if (isSelected) {
                                if (isDark) Color(0xFF1B253D) else Color(0xFFE3F2FD)
                            } else {
                                Color.Transparent
                            }
                            val goldColor = if (isDark) Color(0xFFFFD700) else Color(0xFF9A6A00)
                            val chipText = if (isSelected) {
                                if (isDark) Color(0xFF90CAF9) else Color(0xFF0D47A1)
                            } else if (isLocked) {
                                goldColor.copy(alpha = 0.9f)
                            } else {
                                getTextColor(0.55f)
                            }
                            val chipBorder = if (isSelected) {
                                BorderStroke(1.2.dp, if (isDark) Color(0xFF3F51B5).copy(alpha = 0.85f) else Color(0xFF2196F3))
                            } else if (isLocked) {
                                BorderStroke(1.dp, goldColor.copy(alpha = 0.35f))
                            } else {
                                BorderStroke(1.dp, getTextColor(0.08f))
                            }

                            Surface(
                                onClick = { 
                                    if (isLocked) {
                                        viewModel.triggerBilling(true)
                                    } else {
                                        onDaysCountChanged(days)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp)),
                                shape = RoundedCornerShape(12.dp),
                                color = chipBg,
                                border = chipBorder
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected || isLocked) FontWeight.Black else FontWeight.Bold,
                                    color = chipText,
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Display summary for each day in our list
                    dailyGoldenItems.forEachIndexed { idx, item ->
                        val isItemToday = item.dateStr == todayDateStr
                        DayGoldenSummary(
                            dayLabel = item.dayLabel,
                            windows = item.windows,
                            isToday = isItemToday,
                            isBestDay = bestDayItem != null && bestDayItem.windows.isNotEmpty() && bestDayItem.index == item.index,
                            currentHour = if (isItemToday) currentHourOfDay else -1f,
                            dateSubtext = if (!isItemToday) item.dateSubtext else null,
                            dateStr = item.dateStr,
                            hasUsableData = item.hasUsableData
                        )

                        if (idx < dailyGoldenItems.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 4.dp),
                                color = getTextColor(0.06f)
                            )
                        }
                    }
                }
            }
        } else {
            val hasForecastData = dailyGoldenItems.any { it.hasUsableData }
            val noWindowLevel: RiskLevel? = if (hasForecastData) RiskLevel.DANGER else null
            val noWindowTone = RiskPalette.tone(noWindowLevel, isDark)
            val noWindowTitle = if (hasForecastData) {
                "عدم وجود پنجره صعود ایمن"
            } else {
                "دادهٔ پنجره طلایی در دسترس نیست"
            }
            val noWindowSubtitle = if (hasForecastData) {
                val daysCountPersian = "\u200E" + PersianDateHelper.formatToPersianDigits(effectiveDaysCount)
                "هیچ پنجرهٔ ایمنی در $daysCountPersian روز آینده پیش‌بینی نمی‌شود."
            } else {
                "دادهٔ پیش‌بینی ساعتی و روزانه برای تحلیل پنجره صعود ایمن کافی نیست."
            }
            val noWindowFooter = if (hasForecastData) {
                "با توجه به تحلیل لایه‌های جوی، سرعت باد، احتمال بارش و ریسک صاعقه، صعود در این بازه با خطرات جدی همراه است. لطفاً صعود خود را به تاخیر بیندازید."
            } else {
                "برای محاسبهٔ پنجره طلایی صعود ایمن، دادهٔ پیش‌بینی ساعتی و روزانه لازم است."
            }
            val noWindowIcon = if (hasForecastData) Icons.Default.Warning else Icons.Default.Info

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, noWindowTone.border),
                colors = CardDefaults.cardColors(
                    containerColor = noWindowTone.container
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(noWindowTone.tint.copy(alpha = if (isDark) 0.12f else 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = noWindowIcon,
                                contentDescription = if (hasForecastData) "No Window" else "Forecast Unavailable",
                                tint = noWindowTone.tint,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = noWindowTitle,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Black,
                                color = noWindowTone.tint
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = noWindowSubtitle,
                                fontSize = 9.sp,
                                color = noWindowTone.tint.copy(alpha = if (isDark) 0.7f else 0.8f),
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Days count selection buttons (even in empty state so the user can switch/toggle or see lock state)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(3, 7, 16).forEach { days ->
                            val isLocked = !isPremium && days > 3
                            val isSelected = effectiveDaysCount == days && !isLocked
                            val label = when (days) {
                                3 -> "۳ روزه"
                                7 -> if (isLocked) "۷ روزه 🔒" else "۷ روزه"
                                else -> if (isLocked) "۱۶ روزه 🔒" else "۱۶ روزه"
                            }
                            val chipBg = if (isSelected) {
                                if (isDark) Color(0xFF1B253D) else Color(0xFFE3F2FD)
                            } else {
                                Color.Transparent
                            }
                            val goldColor = if (isDark) Color(0xFFFFD700) else Color(0xFF9A6A00)
                            val chipText = if (isSelected) {
                                if (isDark) Color(0xFF90CAF9) else Color(0xFF0D47A1)
                            } else if (isLocked) {
                                goldColor.copy(alpha = 0.9f)
                            } else {
                                getTextColor(0.55f)
                            }
                            val chipBorder = if (isSelected) {
                                BorderStroke(1.2.dp, if (isDark) Color(0xFF3F51B5).copy(alpha = 0.85f) else Color(0xFF2196F3))
                            } else if (isLocked) {
                                BorderStroke(1.dp, goldColor.copy(alpha = 0.35f))
                            } else {
                                BorderStroke(1.dp, getTextColor(0.08f))
                            }

                            Surface(
                                onClick = { 
                                    if (isLocked) {
                                        viewModel.triggerBilling(true)
                                    } else {
                                        onDaysCountChanged(days)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp)),
                                shape = RoundedCornerShape(12.dp),
                                color = chipBg,
                                border = chipBorder
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected || isLocked) FontWeight.Black else FontWeight.Bold,
                                    color = chipText,
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = noWindowFooter,
                        fontSize = 10.5.sp,
                        color = getTextColor(0.7f),
                        lineHeight = 16.sp
                    )
                }
            }
        }
    }
}
}

@Composable
fun HourlyForecastSection(
    viewModel: WeatherViewModel,
    hourly: com.example.data.remote.HourlyData,
    altitude: Int,
    mountain: com.example.data.local.MountainEntity,
    minutely15: com.example.data.remote.Minutely15Data? = null,
    daily: com.example.data.remote.DailyData? = null,
    units: com.example.data.remote.WeatherUnits? = null,
    apiUtcOffsetSeconds: Int? = null,
    minuteTick: Long = 0L
) {
    val isPremium by viewModel.isPremium.collectAsStateWithLifecycle()
    val peakOffsetHours = remember(mountain, apiUtcOffsetSeconds) {
        // زنجیرهی آفست استاندارد — متادیتای DST-aware پاسخ Open-Meteo اولویت دارد
        com.example.ui.util.AstronomicalCalculator.resolvePeakOffset(
            apiUtcOffsetSeconds = apiUtcOffsetSeconds,
            name = mountain.name,
            latitude = mountain.latitude,
            longitude = mountain.longitude
        )
    }

    // Shared minute clock (passed from HomeScreenContent) — replaces the
    // per-card timer; at most one re-evaluation per real minute.
    val statsTick = minuteTick

    val mountainLocalCalendar = remember(peakOffsetHours, statsTick) {
        val offsetMillis = (peakOffsetHours * 3600 * 1000).toLong()
        val localTimeMillis = System.currentTimeMillis() + offsetMillis
        java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = localTimeMillis
        }
    }

    val todayDateStr = remember(mountainLocalCalendar) {
        val yr = mountainLocalCalendar.get(java.util.Calendar.YEAR)
        val mn = mountainLocalCalendar.get(java.util.Calendar.MONTH) + 1
        val dy = mountainLocalCalendar.get(java.util.Calendar.DAY_OF_MONTH)
        String.format(java.util.Locale.US, "%04d-%02d-%02d", yr, mn, dy)
    }

    val currentHourIdx = remember(hourly, mountain, peakOffsetHours, statsTick) {
        if (hourly.time.isEmpty()) -1 else {
            val offsetMillis = (peakOffsetHours * 3600 * 1000).toLong()
            val localTimeMillis = System.currentTimeMillis() + offsetMillis
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:00", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            val nowStr = sdf.format(java.util.Date(localTimeMillis))
            val dummyCurrent = com.example.data.remote.CurrentWeather(
                time = nowStr,
                temperature2m = 0.0,
                relativeHumidity2m = 0.0,
                apparentTemperature = 0.0,
                precipitation = 0.0,
                snowfall = 0.0,
                weatherCode = 0,
                windSpeed10m = 0.0,
                windDirection10m = 0.0,
                windSpeed80m = 0.0,
                windDirection80m = 0.0,
                surfacePressure = 0.0,
                freezingLevelHeight = 0.0,
                windGusts10m = 0.0,
                visibility = 0.0,
                cloudCover = 0.0,
                isDay = 1,
                dewPoint2m = 0.0
            )
            com.example.ui.util.MountaineeringHelper.findHourlyIndexForCurrent(dummyCurrent, hourly, peakOffsetHours)
        }
    }

    // بازه‌ی نمایش: کل روز جاری (۰۰:۰۰ تا ۲۳:۵۹). کاربر رایگان فقط ۶ ساعت از
    // زمان جاری تا پایان روز را باز می‌بیند؛ کاربر پرو کل ۲۴ ساعت روز جاری را.
    val itemsFlow = remember(hourly, altitude, mountain, currentHourIdx, peakOffsetHours, statsTick, daily, units) {
        if (hourly.time.isEmpty()) emptyList() else {
            val dayStartIdx = hourly.time.indexOfFirst { it.startsWith(todayDateStr) }
            val startIdx = if (dayStartIdx != -1) dayStartIdx else {
                if (currentHourIdx >= 0) (currentHourIdx / 24) * 24 else 0
            }
            val count = 24.coerceAtMost(hourly.time.size - startIdx)
            val sourceElev = mountain.altitude.toDouble()
            val targetElev = altitude.toDouble()
            val lapseOffset = (sourceElev - targetElev) * 0.0065
            val tempUnit = units?.temperature2m ?: "°C"
            val windUnit = units?.windSpeed10m ?: "km/h"
            val wind80Unit = units?.windSpeed80m ?: units?.windSpeed10m ?: "km/h"
            val gustUnit = units?.windGusts10m ?: units?.windSpeed10m ?: "km/h"
            val precipUnit = units?.precipitation ?: "mm"
            val snowUnit = units?.snowfall ?: "cm"

            val rawItems = List(count) { i ->
                val absoluteIdx = startIdx + i
                val fullTime = hourly.time.getOrNull(absoluteIdx) ?: ""
                val hourLabel = parseGoldenHourMinute(fullTime)
                    ?: fullTime.toIntOrNull()?.takeIf { it in 0..23 }?.let {
                        String.format(java.util.Locale.US, "%02d:00", it)
                    }
                val hourP = hourLabel?.let { PersianDateHelper.formatToPersianDigits(it) }
                    ?: "نامشخص"
                val probVal = MountaineeringHelper.sanitizeProbabilityPercentOrNull(
                    hourly.precipitationProbability?.getOrNull(absoluteIdx)
                )

                // Raw values are normalized strictly to metric; missing/corrupt
                // observations stay null/NaN/-1 sentinels (unknown) instead of
                // being coerced into a calm, dry, 0°C hour.
                val rawWind80Norm = MountaineeringHelper.normalizeWindSpeedOrNull(
                    hourly.windSpeed80m?.getOrNull(absoluteIdx),
                    wind80Unit
                )
                val rawWind10Norm = MountaineeringHelper.normalizeWindSpeedOrNull(
                    hourly.windSpeed10m?.getOrNull(absoluteIdx),
                    windUnit
                )
                val rawTempVal = MountaineeringHelper.normalizeTemperatureOrNull(
                    hourly.temperature2m?.getOrNull(absoluteIdx),
                    tempUnit
                )
                val rawHumidity = hourly.relativeHumidity2m?.getOrNull(absoluteIdx)
                val humidityValD = MountaineeringHelper.sanitizeHumidityOrNull(rawHumidity)

                // Standard lapse rate (+0.65°C per 100 m down / -0.65°C per 100 m up)
                val adjTemp = rawTempVal?.plus(lapseOffset)?.takeIf { it.isFinite() }
                val tempP = if (adjTemp == null) {
                    "نامشخص"
                } else {
                    val absTemp = kotlin.math.abs(adjTemp)
                    val tempSign = if (adjTemp < -0.05) "-" else ""
                    "\u200E$tempSign${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", absTemp))}"
                }

                // Relative-layer Hellmann wind profile (same contract as safety core)
                val rawWind80Present = hourly.windSpeed80m?.getOrNull(absoluteIdx) != null
                val adjWind10 = rawWind10Norm?.let {
                    MountaineeringHelper.adjustWindForAltitudeLayer(
                        referenceWind = it,
                        fromAltitudeM = sourceElev,
                        toAltitudeM = targetElev,
                        referenceHeightM = 10.0
                    )
                }
                val adjWindSp = when {
                    rawWind80Present -> rawWind80Norm?.let {
                        MountaineeringHelper.adjustWindForAltitudeLayer(
                            referenceWind = it,
                            fromAltitudeM = sourceElev,
                            toAltitudeM = targetElev,
                            referenceHeightM = 80.0
                        )
                    }
                    adjWind10 != null -> MountaineeringHelper.adjustWindWithAltitude(adjWind10, 10.0, 80.0)
                    else -> null
                }
                val windSpeedPersian = adjWindSp?.toInt()?.let {
                    PersianDateHelper.formatToPersianDigits(it)
                } ?: "نامشخص"

                // Apparent temperature uses the same composite model (wind chill / heat index)
                val isNightHour1 = hourly.isDay?.getOrNull(absoluteIdx) == 0
                val adjApparent = if (adjTemp == null) null else {
                    MountaineeringHelper.calculateApparentTemperatureOrNull(
                        temp = adjTemp,
                        windSpeed = adjWind10,
                        humidityPct = humidityValD,
                        isNight = isNightHour1
                    )
                }
                val apparentP = if (adjApparent == null) {
                    "نامشخص"
                } else {
                    val absApparent = kotlin.math.abs(adjApparent)
                    val apparentSign = if (adjApparent < -0.05) "-" else ""
                    "\u200E$apparentSign${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", absApparent))}"
                }

                val rawWeatherCode = hourly.weatherCode?.getOrNull(absoluteIdx)?.takeIf { it in 0..99 }
                val finalWeatherCode = when {
                    rawWeatherCode == null -> WeatherCodeHelper.UNKNOWN_CODE
                    adjTemp != null -> MountaineeringHelper.adjustWeatherCodeForPhase(
                        weatherCode = rawWeatherCode,
                        tempC = adjTemp,
                        humidityPct = humidityValD
                    )
                    else -> rawWeatherCode
                }

                val humidityVal = humidityValD?.toInt()
                val humidityP = humidityVal?.let { PersianDateHelper.formatToPersianDigits(it) } ?: "نامشخص"

                val capeVal = MountaineeringHelper.sanitizeCapeOrNull(hourly.cape?.getOrNull(absoluteIdx))
                val rawGustVal = hourly.windGusts10m?.getOrNull(absoluteIdx)
                val explicitGust = rawGustVal?.let {
                    MountaineeringHelper.normalizeWindSpeedOrNull(it, gustUnit)
                }
                val adjWindGusts: Double? = if (rawGustVal != null) {
                    // A present-but-corrupt gust stays unknown; never replace it
                    // with a fabricated wind-derived gust.
                    explicitGust?.let {
                        MountaineeringHelper.adjustWindForAltitudeLayer(
                            referenceWind = it,
                            fromAltitudeM = sourceElev,
                            toAltitudeM = targetElev,
                            referenceHeightM = 10.0
                        )
                    }
                } else {
                    val gustBaseWind = adjWind10?.takeIf { it > 0.0 } ?: adjWindSp
                    gustBaseWind?.times(MountaineeringHelper.calculateDynamicGustFactor(capeVal))
                }
                val windGustsP = adjWindGusts?.toInt()?.let {
                    PersianDateHelper.formatToPersianDigits(it)
                } ?: "نامشخص"

                val precMm = MountaineeringHelper.normalizePrecipitationOrNull(
                    hourly.precipitation?.getOrNull(absoluteIdx),
                    precipUnit
                )
                val precP = precMm?.let {
                    PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", it))
                } ?: "نامشخص"

                val cloudsVal = MountaineeringHelper.sanitizeCloudCover(
                    hourly.cloudCover?.getOrNull(absoluteIdx)
                )
                val clouds = cloudsVal?.toInt() ?: -1
                val cloudsP = cloudsVal?.toInt()?.let { PersianDateHelper.formatToPersianDigits(it) } ?: "نامشخص"

                val visVal = MountaineeringHelper.resolveVisibilityMeters(
                    hourly.visibility?.getOrNull(absoluteIdx)
                )
                val vis = visVal ?: -1.0
                val visKm = visVal?.div(1000.0)
                val visP = visKm?.let {
                    PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", it))
                } ?: "نامشخص"

                val freezingVal = MountaineeringHelper.validFreezingLevelMeters(
                    hourly.freezingLevelHeight?.getOrNull(absoluteIdx)
                )
                val freezing = freezingVal ?: -1.0
                val freezingP = freezingVal?.let {
                    PersianDateHelper.formatToPersianDigits(it.toInt())
                } ?: "نامشخص"

                val rawWindDir = hourly.windDirection80m?.getOrNull(absoluteIdx)
                    ?.takeIf { it.isFinite() && it in 0.0..360.0 }
                    ?: hourly.windDirection10m?.getOrNull(absoluteIdx)
                        ?.takeIf { it.isFinite() && it in 0.0..360.0 }
                val windDirP = rawWindDir?.let { com.example.ui.util.MountaineeringHelper.getWindDirectionPersian(it) }
                    ?: "نامشخص"

                val qnhP = MountaineeringHelper.validPressureHpa(hourly.pressureMsl?.getOrNull(absoluteIdx))
                val rawSurfacePress = MountaineeringHelper.validPressureHpa(hourly.surfacePressure?.getOrNull(absoluteIdx))
                val rawPress = resolveDailyPressureHpa(
                    basePressure = rawSurfacePress,
                    qnh = qnhP,
                    baseTempC = rawTempVal,
                    baseAltitudeM = mountain.altitude,
                    targetAltitudeM = altitude,
                    targetTempC = adjTemp
                )
                val pressP = rawPress?.let {
                    PersianDateHelper.formatToPersianDigits(it.toInt())
                } ?: "نامشخص"

                val isNightHour = hourly.isDay?.getOrNull(absoluteIdx) == 0
                val snowfallRate = MountaineeringHelper.normalizeSnowfallCmOrNull(
                    hourly.snowfall?.getOrNull(absoluteIdx),
                    snowUnit
                )
                val phaseTemp = if (adjTemp == null) null else if (humidityValD != null) {
                    MountaineeringHelper.wetBulbTemp(adjTemp, humidityValD)
                } else adjTemp
                val snowDepthCm = MountaineeringHelper.normalizeSnowDepthCmOrNull(
                    hourly.snowDepth?.getOrNull(absoluteIdx),
                    units?.snowDepth ?: "m"
                )
                val hasSnowCover = (snowDepthCm != null && snowDepthCm > 0.0) ||
                    (snowfallRate != null && snowfallRate > 0.0) ||
                    (precMm != null && precMm > 0.0 && phaseTemp != null && phaseTemp <= 0.5)
                val rawHourlyUv = MountaineeringHelper.calculateResolvedUvIndexOrNull(
                    current = com.example.data.remote.CurrentWeather(
                        time = fullTime,
                        isDay = hourly.isDay?.getOrNull(absoluteIdx)
                    ),
                    hourly = hourly,
                    altitude = altitude,
                    mountainAltitude = mountain.altitude,
                    snowCover = hasSnowCover,
                    snowfallRate = snowfallRate,
                    hourlyIndex = absoluteIdx,
                    daily = daily,
                    offsetHours = peakOffsetHours
                )
                val validHourlyUv = rawHourlyUv?.takeIf { it.isFinite() && it in 0.0..25.0 }
                val uvIndexP = when {
                    validHourlyUv == null -> "نامشخص"
                    isNightHour || validHourlyUv <= 0.0 -> "۰.۰"
                    else -> PersianDateHelper.formatToPersianDigits(
                        String.format(java.util.Locale.US, "%.1f", validHourlyUv)
                    )
                }

                CompiledHourlyItem(
                    id = fullTime.ifBlank { "hour-$absoluteIdx" },
                    index = absoluteIdx,
                    hourPersian = hourP,
                    weatherCode = finalWeatherCode,
                    tempVal = adjTemp ?: Double.NaN,
                    tempPersian = tempP,
                    apparentTempVal = adjApparent ?: Double.NaN,
                    apparentTempPersian = apparentP,
                    relativeHumidityVal = humidityVal,
                    relativeHumidityPersian = humidityP,
                    windSpeedVal = adjWindSp ?: Double.NaN,
                    windSpeedPersian = windSpeedPersian,
                    windSpeed10mVal = adjWind10 ?: Double.NaN,
                    windGustsVal = adjWindGusts ?: Double.NaN,
                    windGustsPersian = windGustsP,
                    prob = probVal,
                    probPersian = probVal?.let { PersianDateHelper.formatToPersianDigits(it) } ?: "نامشخص",
                    precipitationMm = precMm ?: Double.NaN,
                    precipitationPersian = precP,
                    cloudCoverVal = clouds,
                    cloudCoverPersian = cloudsP,
                    visibilityMeters = vis,
                    visibilityPersian = visP,
                    freezingLevelMeters = freezing,
                    freezingLevelPersian = freezingP,
                    uvIndexVal = validHourlyUv,
                    uvIndexPersian = uvIndexP,
                    windDirectionVal = rawWindDir,
                    windDirectionPersian = windDirP,
                    pressureVal = rawPress,
                    pressurePersian = pressP,
                    isDay = hourly.isDay?.getOrNull(absoluteIdx)
                )
            }

            rawItems.mapIndexed { i, item ->
                val frostbiteWarn = item.apparentTempVal
                    .takeIf { it.isFinite() && it >= -90.0 && it <= 60.0 }
                    ?.let { MountaineeringHelper.getFrostbiteWindowText(it) }

                val nextItem = rawItems.getOrNull(i + 1)
                val suddenChangeWarn = if (nextItem != null) {
                    val itemWind = item.windSpeedVal.takeIf { it.isFinite() && it in 0.0..350.0 }
                    val nextWind = nextItem.windSpeedVal.takeIf { it.isFinite() && it in 0.0..350.0 }
                    val windDiff = if (itemWind != null && nextWind != null) nextWind - itemWind else null
                    val windPercent = when {
                        itemWind == null || windDiff == null -> null
                        itemWind > 0.0 -> (windDiff / itemWind) * 100.0
                        // شروع باد از صفر هم جهش محسوب می‌شود اگر به آستانه‌ی +۱۰ برسد
                        nextWind != null && nextWind >= 10.0 -> 100.0
                        else -> 0.0
                    }
                    val tempDrop = if (
                        item.tempVal.isFinite() && item.tempVal in -90.0..60.0 &&
                        nextItem.tempVal.isFinite() && nextItem.tempVal in -90.0..60.0
                    ) item.tempVal - nextItem.tempVal else null
                    val itemPressure = item.pressureVal
                    val nextPressure = nextItem.pressureVal
                    val pressureDrop = if (itemPressure != null && nextPressure != null) {
                        itemPressure - nextPressure
                    } else null

                    when {
                        windPercent != null && windDiff != null && windPercent >= 50.0 && windDiff >= 10.0 -> {
                            val pDiff = PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.0f", windDiff))
                            if ((itemWind ?: 0.0) <= 0.0) {
                                "هشدار: شروع ناگهانی باد با سرعت $pDiff ک‌م/س در ساعت بعد"
                            } else {
                                "هشدار: افزایش ۵۰٪+ سرعت باد در ساعت بعد (+$pDiff ک‌م/س)"
                            }
                        }
                        tempDrop != null && tempDrop >= 5.0 -> {
                            val pDrop = PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", tempDrop))
                            "هشدار: افت ناگهانی دمای $pDrop درجه سانتی‌گراد در ساعت بعد"
                        }
                        pressureDrop != null && pressureDrop >= 2.5 -> {
                            val pDrop = PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", pressureDrop))
                            "هشدار: افت شدید فشار هوای $pDrop هکتوپاسکال (احتمال طوفان) در ساعت بعد"
                        }
                        else -> null
                    }
                } else null

                item.copy(
                    frostbiteWarning = frostbiteWarn,
                    suddenChangeWarning = suddenChangeWarn
                )
            }
        }
    }

    var selectedHourIndex by rememberSaveable(mountain.id, altitude) { mutableStateOf(-1) }
    LaunchedEffect(currentHourIdx, itemsFlow, isPremium) {
        val selectedStillValid = selectedHourIndex != -1 &&
            itemsFlow.any { it.index == selectedHourIndex } &&
            !isHourLocked(selectedHourIndex, currentHourIdx, isPremium)
        if (!selectedStillValid) {
            val unlocked = itemsFlow.filterNot { isHourLocked(it.index, currentHourIdx, isPremium) }
            selectedHourIndex = unlocked.firstOrNull { it.index == currentHourIdx }?.index
                ?: unlocked.firstOrNull()?.index
                ?: -1
        }
    }

    val isDark = MaterialTheme.colorScheme.background.isDark
    val currentSelectedHour = itemsFlow.find { it.index == selectedHourIndex }
    val hourlyListState = rememberLazyListState()
    var didScrollToCurrentHour by rememberSaveable(mountain.id, altitude) { mutableStateOf(false) }
    LaunchedEffect(currentHourIdx, itemsFlow, hourlyListState) {
        if (!didScrollToCurrentHour && currentHourIdx >= 0) {
            val currentPos = itemsFlow.indexOfFirst { it.index == currentHourIdx }
            if (currentPos >= 0) {
                hourlyListState.scrollToItem(currentPos)
                didScrollToCurrentHour = true
            }
        }
    }
    
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp, start = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "هواشناسی ساعتی (روز جاری)",
                fontWeight = FontWeight.Black,
                fontSize = 14.sp,
                color = getTextColor()
            )
            val activeElevPersian = remember(altitude) { PersianDateHelper.formatToPersianDigits(altitude) }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isDark) Color(0xFF1B2232) else Color(0xFFE3F2FD),
                border = BorderStroke(1.dp, if (isDark) Color(0xFF3F51B5).copy(alpha = 0.35f) else Color(0xFF90CAF9))
            ) {
                Text(
                    text = "تراز صعود: $activeElevPersian متر",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) Color(0xFF90CAF9) else Color(0xFF1565C0),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        LazyRow(
            state = hourlyListState,
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 8.dp)
        ) {
            items(itemsFlow, key = { it.id }) { item ->
                val isSelected = selectedHourIndex == item.index
                // رایگان: فقط ۶ ساعت از زمان جاری تا پایان روز باز؛ ساعات گذشتهی
                // امروز و ساعات +۶ به بعد قفل. پرو: کل روز جاری باز.
                val isLocked = isHourLocked(item.index, currentHourIdx, isPremium)
                val safetyReport = remember(item, hourly, altitude, mountain, peakOffsetHours, currentHourIdx, daily, units, minutely15) {
                    getHourlySafetyReport(item, hourly, altitude, mountain, peakOffsetHours, minutely15 = minutely15, daily = daily, units = units, isCurrentHour = item.index == currentHourIdx)
                }
                val isCurrent = item.index == currentHourIdx
                // ساعت‌های گذشته‌ی امروز: خُفه (dim) تا از ساعات «الان» و «باقی‌مانده»
                // متمایز شوند. قفل (۶ ساعت رایگان) حالت خودش را می‌سازد و
                // پیشوند when زیر، قفل را قبل از past بررسی می‌کند.
                val isPastHour = currentHourIdx >= 0 && item.index < currentHourIdx
                val cardDimAlpha = if (isLocked) 0.55f else if (isPastHour) 0.5f else 1.0f

                // خانه‌های قفل‌شده: رنگ خنثی بدون رنگ‌بندی ایمنی (مطابق «رادار زمانی»)
                val reportTone = RiskPalette.tone(
                    if (isLocked) null else safetyReport.riskLevel,
                    isDark
                )
                val cardThemeBgColor = if (isLocked) {
                    reportTone.track
                } else if (isSelected) {
                    reportTone.track
                } else {
                    reportTone.container
                }

                // Safe, high-contrast text and border selectors
                val themeAccentColor = reportTone.tint
                val cardThemeBorderColor = if (isSelected) reportTone.tint else reportTone.border

                val borderStroke = BorderStroke(if (isSelected) 2.dp else 1.dp, cardThemeBorderColor)

                Card(
                    modifier = Modifier
                        .width(86.dp)
                        .alpha(cardDimAlpha),
                    shape = RoundedCornerShape(18.dp),
                    border = borderStroke,
                    colors = CardDefaults.cardColors(
                        containerColor = cardThemeBgColor
                    ),
                    onClick = {
                        if (isLocked) {
                            viewModel.triggerBilling(true)
                        } else {
                            selectedHourIndex = item.index
                        }
                    }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // اسلات ثابت برای نشانگر — قفل/نقطه/الان هم‌ارتفاع
                        // دارند تا همهی خانههای ساعتی هماندازه بمانند
                        Box(
                            modifier = Modifier.height(14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                isCurrent -> Box(
                                    modifier = Modifier
                                        .width(22.dp)
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(100))
                                        .background(if (isDark) Color(0xFF00E5FF) else Color(0xFF00B0FF))
                                )
                                isLocked -> {
                                    val lockColor = if (isDark) Color(0xFFFFD700) else Color(0xFFD97706)
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(RoundedCornerShape(100))
                                            .background(lockColor.copy(alpha = 0.20f))
                                            .border(1.dp, lockColor.copy(alpha = 0.5f), RoundedCornerShape(100)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = "قفل اشتراک پرو",
                                            tint = lockColor,
                                            modifier = Modifier.size(8.dp)
                                        )
                                    }
                                }
                                else -> Box(
                                    modifier = Modifier
                                        .size(3.dp)
                                        .clip(RoundedCornerShape(100))
                                        .background(getTextColor(0.15f))
                                )
                            }
                        }
                        Text(
                            text = item.hourPersian,
                            fontSize = 11.sp,
                            color = getTextColor(0.80f),
                            fontWeight = if (isSelected) FontWeight.Black else FontWeight.Bold,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.height(5.dp))
                        
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(themeAccentColor.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = WeatherCodeHelper.getIcon(item.weatherCode, item.isDay),
                                contentDescription = WeatherCodeHelper.getDescription(item.weatherCode, item.isDay),
                                tint = themeAccentColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        // Fixed alert slot: icon-only badges for sudden change / frostbite.
                        Row(
                            modifier = Modifier.height(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            item.suddenChangeWarning?.let { warning ->
                                HourlyAlertBadge(
                                    icon = WeatherMetricIcons.RapidChange,
                                    tint = RiskPalette.tint(RiskLevel.CAUTION, isDark),
                                    contentDescription = warning
                                )
                            }
                            item.frostbiteWarning?.let { warning ->
                                HourlyAlertBadge(
                                    icon = WeatherMetricIcons.WindChill,
                                    tint = RiskPalette.tint(RiskLevel.DANGER, isDark),
                                    contentDescription = warning
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (item.tempVal.isFinite() && item.tempVal in -90.0..60.0) {
                                "${item.tempPersian}°"
                            } else {
                                "نامشخص"
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Black,
                            color = getTextColor(),
                            maxLines = 1
                        )
                        
                        Spacer(modifier = Modifier.height(5.dp))

                        // Micro Line Divider
                        Box(
                            modifier = Modifier
                                .width(28.dp)
                                .height(1.dp)
                                .background(getTextColor(0.08f))
                        )

                        Spacer(modifier = Modifier.height(5.dp))

                        // Hourly Wind speed representation
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = WeatherMetricIcons.Wind,
                                contentDescription = "سرعت باد",
                                tint = getTextColor(0.5f),
                                modifier = Modifier.size(10.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = item.windSpeedPersian,
                                fontSize = 9.sp,
                                color = getTextColor(0.6f),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }

                        Spacer(modifier = Modifier.height(3.dp))

                        // Precipitation Probability
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            val isSnowPrecip = item.weatherCode in 0..99 &&
                                WeatherCodeHelper.isSnowOrIcePrecipitation(item.weatherCode, item.tempVal)
                            val probValue = item.prob
                            val precipTint = if ((probValue ?: 0) <= 0) {
                                getTextColor(0.3f)
                            } else {
                                getPrecipitationAccentColor(active = true, isSnow = isSnowPrecip)
                            }
                            Icon(
                                imageVector = if (item.weatherCode in 0..99) {
                                    WeatherCodeHelper.getPrecipitationTypeIcon(item.weatherCode, item.tempVal)
                                } else {
                                    WeatherMetricIcons.Cloud
                                },
                                contentDescription = when {
                                    item.weatherCode !in 0..99 -> "وضعیت بارش نامشخص"
                                    isSnowPrecip -> "احتمال بارش برف"
                                    else -> "احتمال بارش باران"
                                },
                                tint = precipTint,
                                modifier = Modifier.size(10.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = if (probValue != null) "٪${item.probPersian}" else "٪—",
                                fontSize = 9.sp,
                                color = if ((probValue ?: 0) > 0) precipTint else getTextColor(0.4f),
                                fontWeight = if ((probValue ?: 0) > 0) FontWeight.Black else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // راهنمای قفل پرمیوم — همان الگوی «رادار زمانی پایش ریسک صعود»
        if (!isPremium) {
            Text(
                text = "✨ نمایش ۶ ساعت از زمان جاری تا پایان روز رایگان است. جهت مشاهدهی کل ۲۴ ساعت روز جاری (۰۰:۰۰ تا ۲۳:۵۹) و کابین تحلیل ایمنی ساعتی، اشتراک پرو را فعال کنید.",
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) Color(0xFFFFD700) else Color(0xFFD97706),
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        // Advanced Tactical Analyst Cockpit Panel
        // برای ساعات قفل‌شده (کاربر رایگان) کابین تحلیل نمایش داده نمیشود
        currentSelectedHour?.takeIf { !isHourLocked(it.index, currentHourIdx, isPremium) }?.let { item ->
            val report = remember(item, hourly, altitude, mountain, peakOffsetHours, currentHourIdx, daily, units, minutely15) {
                getHourlySafetyReport(item, hourly, altitude, mountain, peakOffsetHours, minutely15 = minutely15, daily = daily, units = units, isCurrentHour = item.index == currentHourIdx)
            }
            
            // Soft high-contrast theme colours suited matching light/dark theme perfectly
            val cockpitThemeColor = RiskPalette.tint(report.riskLevel, isDark)
            
            val cockpitBg = remember(cockpitThemeColor, isDark) {
                if (isDark) {
                    cockpitThemeColor.copy(alpha = 0.05f)
                } else {
                    cockpitThemeColor.copy(alpha = 0.08f)
                }
            }
            
            val cockpitBorderColor = remember(cockpitThemeColor, isDark) {
                if (isDark) {
                    cockpitThemeColor.copy(alpha = 0.18f)
                } else {
                    cockpitThemeColor.copy(alpha = 0.38f)
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, cockpitBorderColor),
                colors = CardDefaults.cardColors(containerColor = cockpitBg)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp)
                ) {
                    // Title and separate Status Badge to prevent wrapping overlap
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Explore,
                                contentDescription = null,
                                tint = cockpitThemeColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "کابین تحلیل ایمنی صعود در ساعت ${item.hourPersian}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = cockpitThemeColor
                            )
                        }
                        
                        Spacer(modifier = Modifier.height(8.dp))
                        
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Status Badge
                            Surface(
                                shape = RoundedCornerShape(100),
                                color = cockpitThemeColor.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, cockpitThemeColor.copy(alpha = 0.30f))
                            ) {
                                Text(
                                    text = "ضریب ایمنی: ${report.status}",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Black,
                                    color = cockpitThemeColor,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }

                            // Advice Badge
                            Surface(
                                shape = RoundedCornerShape(100),
                                color = if (isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.04f),
                                border = BorderStroke(1.dp, if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.10f))
                            ) {
                                Text(
                                    text = report.advice,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = getTextColor(0.8f),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Brief tactical analysis text block
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isDark) Color.Black.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                            .border(1.dp, if (isDark) Color.White.copy(alpha = 0.03f) else Color.Black.copy(alpha = 0.05f), RoundedCornerShape(14.dp))
                            .padding(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .size(6.dp)
                                    .clip(RoundedCornerShape(100))
                                    .background(cockpitThemeColor)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = report.message,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = getTextColor(),
                                lineHeight = 16.sp
                            )
                        }
                    }

                    if (item.frostbiteWarning != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        val frostbiteTone = RiskPalette.tone(RiskLevel.DANGER, isDark)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = frostbiteTone.container,
                            border = BorderStroke(1.dp, frostbiteTone.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = WeatherMetricIcons.WindChill,
                                    contentDescription = null,
                                    tint = frostbiteTone.tint,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = item.frostbiteWarning,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = frostbiteTone.tint
                                )
                            }
                        }
                    }

                    if (item.suddenChangeWarning != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        val suddenTone = RiskPalette.tone(RiskLevel.CAUTION, isDark)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = suddenTone.container,
                            border = BorderStroke(1.dp, suddenTone.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = WeatherMetricIcons.RapidChange,
                                    contentDescription = null,
                                    tint = suddenTone.tint,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = item.suddenChangeWarning,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = suddenTone.tint
                                )
                            }
                        }
                    }

                    // 2x3 Grid of microclimatic details colored dynamically based on hazard severity
                    Spacer(modifier = Modifier.height(16.dp))

                    // Row 1
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Temp Card (Apparent Temperature / Wind Chill)
                        val apparentStatus = getMetricStatus(report.risks.apparent, isDark)
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(14.dp),
                            border = apparentStatus.border,
                            colors = CardDefaults.cardColors(containerColor = apparentStatus.bg)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(apparentStatus.tint.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = WeatherMetricIcons.WindChill,
                                        contentDescription = null,
                                        tint = apparentStatus.tint,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = "دمای سوزباد (حسی)",
                                        fontSize = 8.sp,
                                        color = getTextColor(0.55f),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(1.dp))
                                    Text(
                                        text = if (item.apparentTempVal.isFinite() && item.apparentTempVal in -90.0..60.0) {
                                            "${item.apparentTempPersian}°C"
                                        } else {
                                            "نامشخص"
                                        },
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Black,
                                        color = apparentStatus.tint
                                    )
                                }
                            }
                        }

                        // Wind Wind Gusts card
                        val windStatus = getMetricStatus(report.risks.wind, isDark)
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(14.dp),
                            border = windStatus.border,
                            colors = CardDefaults.cardColors(containerColor = windStatus.bg)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(windStatus.tint.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = WeatherMetricIcons.Wind,
                                        contentDescription = null,
                                        tint = windStatus.tint,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = "سرعت باد / تندباد",
                                        fontSize = 8.sp,
                                        color = getTextColor(0.55f),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(1.dp))
                                    val windPairText = run {
                                        val speedValid = item.windSpeedVal.isFinite() && item.windSpeedVal in 0.0..350.0
                                        val gustValid = item.windGustsVal.isFinite() && item.windGustsVal in 0.0..350.0
                                        when {
                                            speedValid && gustValid ->
                                                "${item.windSpeedPersian} / ${item.windGustsPersian} ک‌م/س"
                                            speedValid -> "باد: ${item.windSpeedPersian} ک‌م/س | تندباد: نامشخص"
                                            gustValid -> "باد: نامشخص | تندباد: ${item.windGustsPersian} ک‌م/س"
                                            else -> "نامشخص"
                                        }
                                    }
                                    Text(
                                        text = windPairText,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Black,
                                        color = windStatus.tint,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Row 2
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Clouds & Visibility
                        // اسکیل §31: دادهی غایب (visibility=-1) ≠ دادهی خطرناک؛
                        // بدون دادهی دید، فقط پوشش ابر ملاک رنگ‌بندی است.
                        val hasVisData = item.visibilityMeters >= 0.0
                        val cloudsStatus = getMetricStatus(report.risks.visibility, isDark)
                        val cloudsText = if (item.cloudCoverVal < 0) "نامشخص" else "${item.cloudCoverPersian}٪"
                        val visibilityText = if (hasVisData) "${item.visibilityPersian} ک‌م" else "نامشخص"
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(14.dp),
                            border = cloudsStatus.border,
                            colors = CardDefaults.cardColors(containerColor = cloudsStatus.bg)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(cloudsStatus.tint.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = WeatherMetricIcons.Cloud,
                                        contentDescription = null,
                                        tint = cloudsStatus.tint,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = "پوشش ابر / دید افقی",
                                        fontSize = 8.sp,
                                        color = getTextColor(0.55f),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(1.dp))
                                    Text(
                                        text = "$cloudsText / $visibilityText",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Black,
                                        color = cloudsStatus.tint,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // Freezing Level
                        val freezingStatus = getMetricStatus(report.risks.freezing, isDark)
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(14.dp),
                            border = freezingStatus.border,
                            colors = CardDefaults.cardColors(containerColor = freezingStatus.bg)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(freezingStatus.tint.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = WeatherMetricIcons.Frost,
                                        contentDescription = null,
                                        tint = freezingStatus.tint,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = "تراز صفر درجه (انجماد)",
                                        fontSize = 8.sp,
                                        color = getTextColor(0.55f),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(1.dp))
                                    Text(
                                        text = if (item.freezingLevelMeters < 0.0) "نامشخص" else "${item.freezingLevelPersian} متر",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Black,
                                        color = freezingStatus.tint
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Row 3
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Precipitation Card (rain/snow + humidity/fog)
                        val precipitationStatus = getMetricStatus(
                            RiskAggregation.worstOf(
                                report.risks.precipitation,
                                report.risks.humidity
                            ),
                            isDark
                        )
                        val isSnowPrecip = item.weatherCode in 0..99 &&
                            WeatherCodeHelper.isSnowOrIcePrecipitation(item.weatherCode, item.tempVal)
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(14.dp),
                            border = precipitationStatus.border,
                            colors = CardDefaults.cardColors(containerColor = precipitationStatus.bg)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(precipitationStatus.tint.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (item.weatherCode in 0..99) {
                                            WeatherCodeHelper.getPrecipitationTypeIcon(item.weatherCode, item.tempVal)
                                        } else {
                                            WeatherMetricIcons.Cloud
                                        },
                                        contentDescription = when {
                                            item.weatherCode !in 0..99 -> "وضعیت بارش نامشخص"
                                            isSnowPrecip -> "بارش برف"
                                            else -> "بارش باران"
                                        },
                                        tint = precipitationStatus.tint,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = "بارش و رطوبت نسبی",
                                        fontSize = 8.sp,
                                        color = getTextColor(0.55f),
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(1.dp))
                                    val precipText = if (item.precipitationMm.isFinite() && item.precipitationMm >= 0.0) {
                                        "${item.precipitationPersian} م‌م"
                                    } else "نامشخص"
                                    val humidityText = item.relativeHumidityVal?.let { "${item.relativeHumidityPersian}٪" } ?: "نامشخص"
                                    Text(
                                        text = "$precipText / $humidityText",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Black,
                                        color = precipitationStatus.tint,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(1.dp))
                                    Text(
                                        text = item.prob?.let { "احتمال: ٪${item.probPersian}" } ?: "احتمال: نامشخص",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if ((item.prob ?: 0) > 0) precipitationStatus.tint else getTextColor(0.55f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // UV index
                        val uvStatus = getMetricStatus(report.risks.uv, isDark)
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(14.dp),
                            border = uvStatus.border,
                            colors = CardDefaults.cardColors(containerColor = uvStatus.bg)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(uvStatus.tint.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = WeatherMetricIcons.Sun,
                                        contentDescription = null,
                                        tint = uvStatus.tint,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = "شاخص فرابنفش (UV)",
                                        fontSize = 8.sp,
                                        color = getTextColor(0.55f),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(1.dp))
                                    Text(
                                        text = when {
                                            item.uvIndexPersian == "-" || item.uvIndexPersian == "نامشخص" -> "نامشخص"
                                            else -> "${item.uvIndexPersian} UVI"
                                        },
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Black,
                                        color = uvStatus.tint
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Row 4
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Wind Direction Card (risk from altitude-aware wind/gust)
                        val windDirStatus = getMetricStatus(report.risks.wind, isDark)
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(14.dp),
                            border = windDirStatus.border,
                            colors = CardDefaults.cardColors(containerColor = windDirStatus.bg)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(windDirStatus.tint.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = WeatherMetricIcons.WindDirection,
                                        contentDescription = null,
                                        tint = windDirStatus.tint,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = "جهت جریان باد",
                                        fontSize = 8.sp,
                                        color = getTextColor(0.55f),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(1.dp))
                                    Text(
                                        text = item.windDirectionPersian,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Black,
                                        color = windDirStatus.tint
                                    )
                                }
                            }
                        }

                        // Air Pressure Card
                        val pressStatus = getMetricStatus(report.risks.pressure, isDark)
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(14.dp),
                            border = pressStatus.border,
                            colors = CardDefaults.cardColors(containerColor = pressStatus.bg)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(pressStatus.tint.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = WeatherMetricIcons.Pressure,
                                        contentDescription = null,
                                        tint = pressStatus.tint,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = "فشار سطحی هوا",
                                        fontSize = 8.sp,
                                        color = getTextColor(0.55f),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(1.dp))
                                    Text(
                                        text = if (item.pressureVal != null && item.pressurePersian != "نامشخص") "${item.pressurePersian} hPa" else "نامشخص",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Black,
                                        color = pressStatus.tint
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
}

/**
 * Daily forecast chips share the same free/premium day-count contract as the
 * golden-window section: free users are limited to 3 days, premium may select
 * 7/16, and invalid/stale selections fall back to 3.
 */
internal fun resolveEffectiveDailyForecastDays(
    selectedDaysCount: Int,
    isPremium: Boolean
): Int = resolveEffectiveGoldenWindowDays(selectedDaysCount, isPremium)

/**
 * Resolves the altitude-adjusted daily pressure from validated source
 * observations. Corrupt/out-of-range base pressure, base temperature or QNH
 * is treated as missing; a valid QNH is the only allowed sea-level fallback,
 * and when no valid pressure observation remains the result is `null`
 * (unknown) rather than an ISA default.
 */
internal fun resolveDailyPressureHpa(
    basePressure: Double?,
    qnh: Double?,
    baseTempC: Double?,
    baseAltitudeM: Int,
    targetAltitudeM: Int,
    targetTempC: Double?
): Double? {
    val validBase = MountaineeringHelper.validPressureHpa(basePressure)
    val validQnh = MountaineeringHelper.validPressureHpa(qnh)
    val validBaseTemp = MountaineeringHelper.normalizeTemperatureOrNull(baseTempC)
    return when {
        validBase != null && validBaseTemp != null ->
            MountaineeringHelper.calculateBarometricPressure(
                basePressure = validBase,
                baseTemp = validBaseTemp,
                baseAltitude = baseAltitudeM,
                targetAltitude = targetAltitudeM,
                targetTemp = targetTempC,
                qnh = validQnh ?: 1013.25 // ignored when validBase is present
            )
        validQnh != null ->
            MountaineeringHelper.calculateBarometricPressure(
                basePressure = null,
                baseTemp = 15.0, // ISA QNH fallback does not use base temperature
                baseAltitude = baseAltitudeM,
                targetAltitude = targetAltitudeM,
                targetTemp = targetTempC,
                qnh = validQnh
            )
        else -> null
    }
}

/** Parses an ISO `yyyy-MM-dd` day at the given UTC clock time; invalid dates return null. */
internal fun parseIsoDateUtc(
    dateStr: String,
    hour: Int = 12,
    minute: Int = 0,
    second: Int = 0
): java.util.Date? {
    val parts = dateStr.split("-")
    if (parts.size != 3) return null
    val year = parts[0].toIntOrNull() ?: return null
    val month = parts[1].toIntOrNull() ?: return null
    val day = parts[2].toIntOrNull() ?: return null
    if (year !in 1900..2100 || month !in 1..12 || day !in 1..31) return null
    if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null
    val calendar = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
        isLenient = false
        clear()
        set(year, month - 1, day, hour, minute, second)
    }
    return try {
        calendar.time
    } catch (e: Exception) {
        null
    }
}

/**
 * Adjusts phase only when both a valid WMO code and a finite temperature
 * exist; missing/corrupt codes return `-1` (unknown) rather than clear sky (0).
 */
internal fun resolveDailyWeatherCode(
    rawCode: Int?,
    tempC: Double?,
    humidityPct: Double?
): Int {
    val code = rawCode?.takeIf { it in 0..99 } ?: return -1
    val validTemp = tempC?.takeIf { it.isFinite() } ?: return code
    return MountaineeringHelper.adjustWeatherCodeForPhase(code, validTemp, humidityPct)
}

data class CompiledDailyItem(
    val index: Int,
    val dayName: String,
    val shamsiDate: String,
    val tempMaxPersian: String,
    val tempMinPersian: String,
    val rawTempMax: Double?,
    val rawTempMin: Double?,
    val adjustedTempMaxC: Double? = null,
    val adjustedTempMinC: Double? = null,
    val apparentMinC: Double? = null,
    val apparentMaxC: Double? = null,
    val adjustedWindMaxKmh: Double? = null,
    val adjustedWindGustMaxKmh: Double? = null,
    val resolvedUvMax: Double? = null,
    val precipSumMm: Double? = null,
    val snowfallSumCm: Double? = null,
    val weatherCode: Int,
    val weatherDesc: String,
    val worstHourIsDay: Int? = null,
    val safetyLabel: String,
    val safetyDescription: String,
    val riskLevel: RiskLevel?,
    val risks: DailyRiskLevels,
    val safeHoursCount: Int = 0,
    val totalHoursCount: Int = 0,
    val diurnalSwing: Double = 0.0,
    val diurnalSwingWarning: String? = null,
    val precipProbMax: Int? = null,
    val precipIsSnow: Boolean = false
)

@Composable
fun DailyForecastSection(
    viewModel: WeatherViewModel,
    daily: com.example.data.remote.DailyData,
    hourly: com.example.data.remote.HourlyData?,
    altitude: Int,
    mountain: com.example.data.local.MountainEntity,
    selectedDaysCount: Int,
    onDaysCountChanged: (Int) -> Unit,
    units: com.example.data.remote.WeatherUnits? = null,
    apiUtcOffsetSeconds: Int? = null,
    minuteTick: Long = 0L
) {
    val isDark = MaterialTheme.colorScheme.background.isDark
    var expandedIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    val isPremium by viewModel.isPremium.collectAsStateWithLifecycle()
    val effectiveDaysCount = remember(selectedDaysCount, isPremium) {
        resolveEffectiveDailyForecastDays(selectedDaysCount, isPremium)
    }

    val peakOffsetHours = remember(mountain, apiUtcOffsetSeconds) {
        // زنجیرهی آفست استاندارد — متادیتای DST-aware پاسخ Open-Meteo اولویت دارد
        com.example.ui.util.AstronomicalCalculator.resolvePeakOffset(
            apiUtcOffsetSeconds = apiUtcOffsetSeconds,
            name = mountain.name,
            latitude = mountain.latitude,
            longitude = mountain.longitude
        )
    }

    // Shared minute clock (passed from HomeScreenContent) — replaces the
    // per-card timer; at most one re-evaluation per real minute.
    val statsTick = minuteTick

    val mountainLocalCalendar = remember(peakOffsetHours, statsTick) {
        val offsetMillis = (peakOffsetHours * 3600 * 1000).toLong()
        val localTimeMillis = System.currentTimeMillis() + offsetMillis
        java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = localTimeMillis
        }
    }

    val todayDateStr = remember(mountainLocalCalendar) {
        val yr = mountainLocalCalendar.get(java.util.Calendar.YEAR)
        val mn = mountainLocalCalendar.get(java.util.Calendar.MONTH) + 1
        val dy = mountainLocalCalendar.get(java.util.Calendar.DAY_OF_MONTH)
        String.format(java.util.Locale.US, "%04d-%02d-%02d", yr, mn, dy)
    }

    val compiledItems = remember(daily, hourly, altitude, mountain, isDark, todayDateStr, peakOffsetHours, units, statsTick) {
        val daysCount = daily.time.size
        val diff = mountain.altitude - altitude
        val tempUnit = units?.temperature2m ?: "°C"
        val windUnit = units?.windSpeed10m ?: "km/h"
        val wind80Unit = units?.windSpeed80m ?: units?.windSpeed10m ?: "km/h"
        val gustUnit = units?.windGusts10m ?: units?.windSpeed10m ?: "km/h"
        val precipUnit = units?.precipitation ?: "mm"
        val snowUnit = units?.snowfall ?: "cm"
        val sourceElevationM = mountain.altitude.toDouble()
        val targetElevationM = altitude.toDouble()
        val lapseOffsetFromSource = (sourceElevationM - targetElevationM) * 0.0065

        val offsetMillis = (peakOffsetHours * 3600 * 1000).toLong()
        val localTimeMillis = System.currentTimeMillis() + offsetMillis
        val calendar = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = localTimeMillis
        }
        calendar.add(java.util.Calendar.DAY_OF_YEAR, 1)
        val tomorrowDateStr = String.format(java.util.Locale.US, "%04d-%02d-%02d", calendar.get(java.util.Calendar.YEAR), calendar.get(java.util.Calendar.MONTH) + 1, calendar.get(java.util.Calendar.DAY_OF_MONTH))
        calendar.add(java.util.Calendar.DAY_OF_YEAR, 1)
        val dayAfterTomorrowDateStr = String.format(java.util.Locale.US, "%04d-%02d-%02d", calendar.get(java.util.Calendar.YEAR), calendar.get(java.util.Calendar.MONTH) + 1, calendar.get(java.util.Calendar.DAY_OF_MONTH))

        val validIndices = java.util.ArrayList<Int>()
        for (idx in daily.time.indices) {
            val dateStr = daily.time.getOrNull(idx) ?: ""
            if (dateStr.isNotEmpty() && dateStr >= todayDateStr &&
                parseIsoDateUtc(dateStr, 12, 0, 0) != null
            ) {
                validIndices.add(idx)
            }
        }
        validIndices.map { i ->
            val dateStr = daily.time.getOrNull(i) ?: ""
            val dName = PersianDateHelper.getPersianDayOfWeek(dateStr)
            val shamsi = PersianDateHelper.getJalaliNumericDateString(dateStr)
            
            val label = when (dateStr) {
                todayDateStr -> "امروز"
                tomorrowDateStr -> "فردا"
                dayAfterTomorrowDateStr -> "پس‌فردا"
                else -> dName
            }
            
            val foundIdx = hourly?.time?.indexOfFirst { it.startsWith(dateStr) }?.takeIf { it != -1 }
            val rawTempMaxValue = daily.temperature2mMax.getOrNull(i)
            val rawTempMinValue = daily.temperature2mMin.getOrNull(i)
            val rawTempMax = MountaineeringHelper.normalizeTemperatureOrNull(
                rawTempMaxValue,
                tempUnit
            )
            val rawTempMin = MountaineeringHelper.normalizeTemperatureOrNull(
                rawTempMinValue,
                tempUnit
            )
            val hourlyDayTemps = if (hourly != null && foundIdx != null) {
                val end = minOf(foundIdx + 24, hourly.time.size)
                (foundIdx until end).mapNotNull { idx ->
                    hourly.temperature2m?.getOrNull(idx)
                        ?.let { MountaineeringHelper.normalizeTemperatureOrNull(it, tempUnit) }
                        ?.plus(lapseOffsetFromSource)
                }
            } else emptyList()
            // Only absent daily extremes fall back to hourly values; a
            // present-but-corrupt daily observation stays unknown.
            var adjTempMax = when {
                rawTempMax != null -> rawTempMax + lapseOffsetFromSource
                rawTempMaxValue != null -> null
                else -> hourlyDayTemps.maxOrNull()
            }
            var adjTempMin = when {
                rawTempMin != null -> rawTempMin + lapseOffsetFromSource
                rawTempMinValue != null -> null
                else -> hourlyDayTemps.minOrNull()
            }

            val rawDailyWeatherCode = daily.weatherCode.getOrNull(i)
            val rawDailyHumidity = averageHourlyHumidityForDate(hourly, dateStr)
            val dailyPrecipSum = MountaineeringHelper.normalizePrecipitationOrNull(
                daily.precipitationSum?.getOrNull(i),
                precipUnit
            )
            val dailySnowfallSum = MountaineeringHelper.normalizeSnowfallCmOrNull(
                daily.snowfallSum?.getOrNull(i),
                snowUnit
            )
            var wCode = resolveDailyWeatherCode(rawDailyWeatherCode, adjTempMin, rawDailyHumidity)

            val rawWindMax = MountaineeringHelper.normalizeWindSpeedOrNull(
                daily.windSpeed10mMax?.getOrNull(i),
                windUnit
            )
            val adjWindSpeedMax = rawWindMax?.let {
                MountaineeringHelper.adjustWindForAltitudeLayer(
                    referenceWind = it,
                    fromAltitudeM = sourceElevationM,
                    toAltitudeM = targetElevationM,
                    referenceHeightM = 10.0
                )
            }
            val dayCapeVal = MountaineeringHelper.sanitizeCapeOrNull(
                foundIdx?.let { hourly?.cape?.getOrNull(it) }
            )
            val rawGustsMaxValue = daily.windGusts10mMax?.getOrNull(i)
            val rawGustsMax = if (rawGustsMaxValue != null) {
                // A present-but-corrupt daily gust stays unknown; only an
                // absent daily gust may be derived from the daily wind.
                MountaineeringHelper.normalizeWindSpeedOrNull(rawGustsMaxValue, gustUnit)
            } else {
                rawWindMax?.times(MountaineeringHelper.calculateDynamicGustFactor(dayCapeVal))
            }
            val adjWindGustsMax = rawGustsMax?.let {
                MountaineeringHelper.adjustWindForAltitudeLayer(
                    referenceWind = it,
                    fromAltitudeM = sourceElevationM,
                    toAltitudeM = targetElevationM,
                    referenceHeightM = 10.0
                )
            }

            val worstTemp = adjTempMin
            val worstWind = adjWindSpeedMax
            val adjWindSpeed80Max = adjWindSpeedMax?.let {
                MountaineeringHelper.adjustWindWithAltitude(it, 10.0, 80.0)
            }

            val appMinVal = MountaineeringHelper.calculateApparentTemperatureOrNull(
                temp = worstTemp,
                windSpeed = worstWind,
                humidityPct = rawDailyHumidity
            )
            val appMaxVal = MountaineeringHelper.calculateApparentTemperatureOrNull(
                temp = adjTempMax,
                windSpeed = worstWind,
                humidityPct = rawDailyHumidity
            )
            val hourlyBaseTempC = MountaineeringHelper.normalizeTemperatureOrNull(
                foundIdx?.let { hourly?.temperature2m?.getOrNull(it) },
                tempUnit
            )
            val dailyMinTempC = MountaineeringHelper.normalizeTemperatureOrNull(
                daily.temperature2mMin?.getOrNull(i),
                tempUnit
            )
            val baseTempCForPressure = hourlyBaseTempC ?: dailyMinTempC
            val dayBaseSurfacePressure = MountaineeringHelper.validPressureHpa(
                foundIdx?.let { hourly?.surfacePressure?.getOrNull(it) }
            )
            val dailyQnh = MountaineeringHelper.validPressureHpa(
                foundIdx?.let { hourly?.pressureMsl?.getOrNull(it) }
            )
            val adjPressure = resolveDailyPressureHpa(
                basePressure = dayBaseSurfacePressure,
                qnh = dailyQnh,
                baseTempC = baseTempCForPressure,
                baseAltitudeM = mountain.altitude,
                targetAltitudeM = altitude,
                targetTempC = worstTemp
            )
            val dewPointVal = if (worstTemp != null && rawDailyHumidity != null) {
                MountaineeringHelper.calculateDewPoint(worstTemp, rawDailyHumidity)
            } else null
            val dayWindDir10m = foundIdx?.let { hourly?.windDirection10m?.getOrNull(it) }
                ?.takeIf { it.isFinite() }
            val dayWindDir80m = foundIdx?.let { hourly?.windDirection80m?.getOrNull(it) }
                ?.takeIf { it.isFinite() }
            val dayFreezingLevel = foundIdx?.let { hourly?.freezingLevelHeight?.getOrNull(it) }
                ?.takeIf { it.isFinite() && it >= 0.0 }

            val dailyPrecipProbMax = MountaineeringHelper.sanitizeProbabilityPercentOrNull(
                daily.precipitationProbabilityMax?.getOrNull(i)
            )
            val dailySimulationInputsComplete =
                rawTempMax != null && rawTempMin != null &&
                    adjTempMax != null && adjTempMin != null &&
                    appMinVal != null && appMaxVal != null &&
                    rawWindMax != null &&
                    adjWindGustsMax != null &&
                    rawDailyWeatherCode != null && rawDailyWeatherCode in 0..99 &&
                    dailyPrecipSum != null && dailySnowfallSum != null &&
                    dailyPrecipProbMax != null
            val initialDailyReport: com.example.ui.util.SafetyReport? =
                if (dailySimulationInputsComplete && worstWind != null) {
                    val dailySimulatedCurrent = com.example.data.remote.CurrentWeather(
                        time = dateStr,
                        temperature2m = worstTemp,
                        relativeHumidity2m = rawDailyHumidity,
                        apparentTemperature = appMinVal,
                        precipitation = dailyPrecipSum,
                        snowfall = dailySnowfallSum,
                        weatherCode = wCode,
                        windSpeed10m = worstWind,
                        windDirection10m = dayWindDir10m,
                        windSpeed80m = adjWindSpeed80Max,
                        windDirection80m = dayWindDir80m,
                        surfacePressure = adjPressure,
                        pressureMsl = dailyQnh,
                        freezingLevelHeight = dayFreezingLevel,
                        windGusts10m = adjWindGustsMax,
                        visibility = -1.0,
                        cloudCover = -1.0,
                        cloudCoverLow = foundIdx?.let { MountaineeringHelper.sanitizeCloudCover(hourly?.cloudCoverLow?.getOrNull(it)) },
                        cloudCoverMid = foundIdx?.let { MountaineeringHelper.sanitizeCloudCover(hourly?.cloudCoverMid?.getOrNull(it)) },
                        cloudCoverHigh = foundIdx?.let { MountaineeringHelper.sanitizeCloudCover(hourly?.cloudCoverHigh?.getOrNull(it)) },
                        soilTemperature0cm = foundIdx?.let { hourly?.soilTemperature0cm?.getOrNull(it) },
                        isDay = null,
                        dewPoint2m = dewPointVal,
                        cape = dayCapeVal
                    )
                    com.example.ui.util.MountaineeringHelper.evaluateSafety(
                        current = dailySimulatedCurrent,
                        hourly = hourly?.takeIf { foundIdx != null },
                        daily = daily,
                        offsetHours = peakOffsetHours,
                        altitudeOverride = altitude,
                        hourIndexOverride = foundIdx,
                        slopeAngle = mountain.slopeAngle,
                        aspect = mountain.aspect,
                        summitElevation = mountain.altitude.toDouble(),
                        baseElevation = (mountain.altitude - 1500.0).coerceAtLeast(1000.0),
                        units = units,
                        latitude = mountain.latitude,
                        longitude = mountain.longitude,
                        useMinutely15 = false
                    )
                } else null
            var finalDailyReport = initialDailyReport

            // Same phase-temp helper as evaluateDailyRisks so snow-phase and UV
            // snow-cover detection stay consistent without inventing humidity.
            val dailyWetBulbMin = resolveDailySnowPhaseTemp(adjTempMin, rawDailyHumidity)
            val daySnowDepthCm = foundIdx?.let { hourly?.snowDepth?.getOrNull(it) }?.let {
                MountaineeringHelper.normalizeSnowDepthCmOrNull(it, units?.snowDepth ?: "m")
            }
            val dailyUvSnowCover = (daySnowDepthCm != null && daySnowDepthCm > 0.0) ||
                (dailySnowfallSum != null && dailySnowfallSum > 0.0) ||
                (dailyPrecipSum != null && dailyPrecipSum > 0.0 &&
                    dailyWetBulbMin != null && dailyWetBulbMin <= 0.5)
            val resolvedDailyUv = com.example.ui.util.MountaineeringHelper.calculateResolvedUvIndexOrNull(
                current = com.example.data.remote.CurrentWeather(
                    time = "${dateStr}T12:00",
                    isDay = 1
                ),
                hourly = null,
                altitude = altitude,
                mountainAltitude = mountain.altitude,
                snowCover = dailyUvSnowCover,
                snowfallRate = dailySnowfallSum,
                daily = daily,
                hourlyIndex = i * 24 + 12,
                offsetHours = peakOffsetHours
            )

            var safeHoursCount = 0
            var totalHoursCount = 0
            var hourlyWorstRisks: DailyRiskLevels? = null
            var hourlyObservationsIncomplete = false
            // کد WMO و وضعیت روز/شبِ «بدترین ساعت» که گزارش ایمنی روز از آن انتخاب می‌شود —
            // تا آیکون/توضیح با رنگ ایمنی هم‌منبع باشند. (کد تجمیعی daily تمایز
            // روز/شب ندارد؛ طبق §21 اسکیل 0=صاف شب با 0=صاف روز یکسان است)
            var worstHourIsDay: Int? = null
            var worstHourCode: Int? = null

            val dayHourIdx = if (hourly != null) {
                foundIdx?.takeIf { it in hourly.time.indices }
            } else null
            if (hourly != null && dayHourIdx != null) {
                val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH", java.util.Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }
                val nowPrefix = sdf.format(java.util.Date(localTimeMillis))
                val currentHourIdx = hourly.time.indexOfFirst { it.startsWith(nowPrefix) }

                val startHourIdx = if (dateStr == todayDateStr && currentHourIdx != -1 && currentHourIdx >= dayHourIdx) {
                    currentHourIdx
                } else {
                    dayHourIdx
                }
                val endHourIdx = dayHourIdx + 23

                if (startHourIdx < hourly.time.size) {
                    var worstStatus: com.example.ui.util.SafetyStatus? = finalDailyReport?.status
                    var worstReport: com.example.ui.util.SafetyReport? = finalDailyReport
                    var localSafeCount = 0
                    var localTotalCount = 0
                    
                    for (absoluteHourIdx in startHourIdx..endHourIdx) {
                        if (absoluteHourIdx >= hourly.time.size) break
                        localTotalCount++
                        val fullTime = hourly.time.getOrNull(absoluteHourIdx) ?: ""
                        
                        val hourTempRaw = hourly.temperature2m?.getOrNull(absoluteHourIdx)
                        val normTempVal = MountaineeringHelper.normalizeTemperatureOrNull(hourTempRaw, tempUnit)
                        val adjTemp = normTempVal?.plus(lapseOffsetFromSource)

                        val rawWind10 = MountaineeringHelper.normalizeWindSpeedOrNull(
                            hourly.windSpeed10m?.getOrNull(absoluteHourIdx),
                            windUnit
                        )
                        val rawWind80 = MountaineeringHelper.normalizeWindSpeedOrNull(
                            hourly.windSpeed80m?.getOrNull(absoluteHourIdx),
                            wind80Unit
                        )
                        val rawHourCode = hourly.weatherCode?.getOrNull(absoluteHourIdx)
                        val precMm = MountaineeringHelper.normalizePrecipitationOrNull(
                            hourly.precipitation?.getOrNull(absoluteHourIdx),
                            precipUnit
                        )
                        val snowfallVal = MountaineeringHelper.normalizeSnowfallCmOrNull(
                            hourly.snowfall?.getOrNull(absoluteHourIdx),
                            snowUnit
                        )
                        val baseHumidity = MountaineeringHelper.sanitizeHumidityOrNull(
                            hourly.relativeHumidity2m?.getOrNull(absoluteHourIdx)
                        )
                        // A day or hour without complete critical observations
                        // (temperature, wind, weather code, precipitation/snow,
                        // humidity) cannot be certified as safe; count it in the
                        // denominator but never as a safe hour and never feed
                        // fabricated defaults into the risk engine.
                        if (adjTemp == null ||
                            (rawWind10 == null && rawWind80 == null) ||
                            rawHourCode == null || rawHourCode !in 0..99 ||
                            precMm == null || snowfallVal == null || baseHumidity == null
                        ) {
                            hourlyObservationsIncomplete = true
                            continue
                        }
                        val adjWind10: Double? = rawWind10?.let {
                            MountaineeringHelper.adjustWindForAltitudeLayer(
                                referenceWind = it,
                                fromAltitudeM = sourceElevationM,
                                toAltitudeM = targetElevationM,
                                referenceHeightM = 10.0
                            )
                        }
                        val adjWind80: Double? = when {
                            rawWind80 != null -> MountaineeringHelper.adjustWindForAltitudeLayer(
                                referenceWind = rawWind80,
                                fromAltitudeM = sourceElevationM,
                                toAltitudeM = targetElevationM,
                                referenceHeightM = 80.0
                            )
                            adjWind10 != null -> MountaineeringHelper.adjustWindWithAltitude(adjWind10, 10.0, 80.0)
                            else -> null
                        }
                        val adjWindSp = adjWind80?.takeIf { it > 0.0 } ?: adjWind10 ?: adjWind80 ?: continue
                        val adjWindForChill = adjWind10?.takeIf { it > 0.0 } ?: adjWindSp

                        val isNightHour2 = hourly.isDay?.getOrNull(absoluteHourIdx) == 0
                        val basePressureHour = MountaineeringHelper.validPressureHpa(
                            hourly.surfacePressure?.getOrNull(absoluteHourIdx)
                        )
                        val hourQnh = MountaineeringHelper.validPressureHpa(
                            hourly.pressureMsl?.getOrNull(absoluteHourIdx)
                        )
                        val adjPressureHour = resolveDailyPressureHpa(
                            basePressure = basePressureHour,
                            qnh = hourQnh,
                            baseTempC = normTempVal,
                            baseAltitudeM = mountain.altitude,
                            targetAltitudeM = altitude,
                            targetTempC = adjTemp
                        )
                        val adjustedHumidity = if (
                            basePressureHour != null && adjPressureHour != null
                        ) {
                            MountaineeringHelper.adjustHumidityWithAltitude(
                                baseHumidity = baseHumidity,
                                baseTemp = normTempVal,
                                basePressure = basePressureHour,
                                targetTemp = adjTemp,
                                targetPressure = adjPressureHour
                            )
                        } else baseHumidity
                        val safeAdjustedHumidity = adjustedHumidity ?: baseHumidity
                        val adjApparent = MountaineeringHelper.calculateApparentTemperatureOrNull(
                            temp = adjTemp,
                            windSpeed = adjWindForChill,
                            humidityPct = safeAdjustedHumidity
                        )
                        if (adjApparent == null) {
                            hourlyObservationsIncomplete = true
                            continue
                        }
                        if (adjTempMax == null || adjTemp > adjTempMax) adjTempMax = adjTemp
                        if (adjTempMin == null || adjTemp < adjTempMin) adjTempMin = adjTemp

                        val capeHour = MountaineeringHelper.sanitizeCapeOrNull(
                            hourly.cape?.getOrNull(absoluteHourIdx)
                        )
                        val rawGustPresent = hourly.windGusts10m?.getOrNull(absoluteHourIdx) != null
                        val rawWindGusts = MountaineeringHelper.normalizeWindSpeedOrNull(
                            hourly.windGusts10m?.getOrNull(absoluteHourIdx),
                            gustUnit
                        )
                        val adjWindGusts: Double? = if (rawGustPresent) {
                            // An explicit gust observation that is corrupt
                            // stays unknown; never replace it with a derived gust.
                            rawWindGusts?.let {
                                MountaineeringHelper.adjustWindForAltitudeLayer(
                                    referenceWind = it,
                                    fromAltitudeM = sourceElevationM,
                                    toAltitudeM = targetElevationM,
                                    referenceHeightM = 10.0
                                )
                            }
                        } else {
                            val gustBaseWind = adjWind10?.takeIf { it > 0.0 } ?: adjWindSp
                            gustBaseWind * MountaineeringHelper.calculateDynamicGustFactor(capeHour)
                        }
                        val cloudsRaw = hourly.cloudCover?.getOrNull(absoluteHourIdx)
                        val clouds = if (cloudsRaw != null && cloudsRaw.isFinite() && cloudsRaw >= 0.0) {
                            cloudsRaw.coerceIn(0.0, 100.0).toInt()
                        } else -1
                        val freezing = hourly.freezingLevelHeight?.getOrNull(absoluteHourIdx)?.takeIf { it.isFinite() && it >= 0.0 }
                        val dewPointValHour = MountaineeringHelper.calculateDewPoint(adjTemp, safeAdjustedHumidity)
                        val resolvedHourVisibility = MountaineeringHelper.resolveVisibilityMeters(
                            hourly.visibility?.getOrNull(absoluteHourIdx)
                        )
                        val adjustedHourCode = MountaineeringHelper.adjustWeatherCodeForPhase(
                            weatherCode = rawHourCode,
                            tempC = adjTemp,
                            humidityPct = safeAdjustedHumidity
                        )
                        val hourWindDir10m = hourly.windDirection10m?.getOrNull(absoluteHourIdx)
                            ?.takeIf { it.isFinite() }
                        val hourWindDir80m = hourly.windDirection80m?.getOrNull(absoluteHourIdx)
                            ?.takeIf { it.isFinite() }

                        val hourSimulatedCurrent = com.example.data.remote.CurrentWeather(
                            time = fullTime,
                            temperature2m = adjTemp,
                            relativeHumidity2m = safeAdjustedHumidity,
                            apparentTemperature = adjApparent,
                            precipitation = precMm,
                            snowfall = snowfallVal,
                            weatherCode = adjustedHourCode,
                            windSpeed10m = adjWindForChill,
                            windDirection10m = hourWindDir10m,
                            windSpeed80m = adjWindSp,
                            windDirection80m = hourWindDir80m,
                            surfacePressure = adjPressureHour,
                            pressureMsl = hourQnh,
                            freezingLevelHeight = freezing,
                            windGusts10m = adjWindGusts,
                            visibility = resolvedHourVisibility,
                            cloudCover = if (clouds == -1) null else clouds.toDouble(),

                            cloudCoverLow = MountaineeringHelper.sanitizeCloudCover(hourly.cloudCoverLow?.getOrNull(absoluteHourIdx)),
                            cloudCoverMid = MountaineeringHelper.sanitizeCloudCover(hourly.cloudCoverMid?.getOrNull(absoluteHourIdx)),
                            cloudCoverHigh = MountaineeringHelper.sanitizeCloudCover(hourly.cloudCoverHigh?.getOrNull(absoluteHourIdx)),
                            soilTemperature0cm = hourly.soilTemperature0cm?.getOrNull(absoluteHourIdx),
                            isDay = hourly.isDay?.getOrNull(absoluteHourIdx),
                            dewPoint2m = dewPointValHour,
                            cape = capeHour,
                            snowDepth = hourly.snowDepth?.getOrNull(absoluteHourIdx)
                        )

                        val hourReport = com.example.ui.util.MountaineeringHelper.evaluateSafety(
                            current = hourSimulatedCurrent,
                            hourly = hourly,
                            daily = daily,
                            offsetHours = peakOffsetHours,
                            altitudeOverride = altitude,
                            hourIndexOverride = absoluteHourIdx,
                            slopeAngle = mountain.slopeAngle,
                            aspect = mountain.aspect,
                            summitElevation = mountain.altitude.toDouble(),
                            baseElevation = (mountain.altitude - 1500.0).coerceAtLeast(1000.0),
                            units = units,
                            latitude = mountain.latitude,
                            longitude = mountain.longitude,
                            useMinutely15 = false
                        )

                        val hourRisks = evaluateHourlyRisks(
                            tempC = adjTemp,
                            apparentC = adjApparent,
                            windSpeedKmh = adjWindSp,
                            windGustKmh = adjWindGusts,
                            altitudeM = altitude,
                            humidityPct = safeAdjustedHumidity,
                            precipitationMm = precMm,
                            precipProbabilityPct = MountaineeringHelper.sanitizeProbabilityPercentOrNull(
                                hourly.precipitationProbability?.getOrNull(absoluteHourIdx)
                            ),
                            snowfallCm = snowfallVal,
                            visibilityMeters = resolvedHourVisibility,
                            cloudCoverPct = if (clouds == -1) null else clouds.toDouble(),
                            freezingLevelM = freezing,
                            uvIndex = resolvedDailyUv,
                            isNight = isNightHour2,
                            capeJKg = capeHour,
                            weatherCode = adjustedHourCode,
                            pressureHpa = adjPressureHour
                        )
                        hourlyWorstRisks = hourlyWorstRisks?.let { mergeDailyRisk(it, hourRisks) }
                            ?: hourRisks.asDailyRiskLevels()

                        val hourCentralRisk = hourRisks.overall
                        if (hourCentralRisk == null) {
                            // Missing/corrupt critical observations: never count
                            // this hour as safe or promote its engine report as
                            // the day's representative GREEN state.
                            hourlyObservationsIncomplete = true
                        } else {
                            if (hourReport.status == com.example.ui.util.SafetyStatus.GREEN &&
                                hourCentralRisk == RiskLevel.SAFE
                            ) {
                                localSafeCount++
                            }

                            val scoreWeight = when (hourReport.status) {
                                com.example.ui.util.SafetyStatus.RED -> 3
                                com.example.ui.util.SafetyStatus.YELLOW -> 2
                                com.example.ui.util.SafetyStatus.GREEN -> 1
                            }

                            val worstWeight = when (worstStatus) {
                                com.example.ui.util.SafetyStatus.RED -> 3
                                com.example.ui.util.SafetyStatus.YELLOW -> 2
                                com.example.ui.util.SafetyStatus.GREEN -> 1
                                null -> 0
                            }

                            val hourIsDay = hourSimulatedCurrent.isDay?.takeIf { it == 0 || it == 1 }
                            if (scoreWeight > worstWeight) {
                                worstStatus = hourReport.status
                                worstReport = hourReport
                                worstHourIsDay = hourIsDay
                                worstHourCode = adjustedHourCode
                            } else if (scoreWeight == worstWeight) {
                                val currentWorstScore = worstReport?.riskScore ?: -1
                                if (hourReport.riskScore > currentWorstScore) {
                                    worstStatus = hourReport.status
                                    worstReport = hourReport
                                    worstHourIsDay = hourIsDay
                                    worstHourCode = adjustedHourCode
                                }
                            }
                        }
                    }
                    finalDailyReport = worstReport
                    safeHoursCount = localSafeCount
                    totalHoursCount = localTotalCount
                    worstHourCode?.let { wCode = it }
                }
            }

            val wDesc = WeatherCodeHelper.getDescription(wCode, worstHourIsDay)

            val dailyIsSnowEvent = (dailySnowfallSum != null && dailySnowfallSum > 0.0) ||
                (dailyPrecipSum != null && dailyPrecipSum > 0.0 &&
                    dailyWetBulbMin != null && dailyWetBulbMin.isFinite() && dailyWetBulbMin <= 0.5) ||
                (rawDailyWeatherCode != null && rawDailyWeatherCode in 0..99 &&
                    WeatherCodeHelper.isSnowOrIcePrecipitation(rawDailyWeatherCode)) ||
                (wCode in 0..99 && WeatherCodeHelper.isSnowOrIcePrecipitation(wCode))

            val finalApparentMin = MountaineeringHelper.calculateApparentTemperatureOrNull(
                temp = adjTempMin,
                windSpeed = adjWindSpeedMax,
                humidityPct = rawDailyHumidity
            )
            val finalApparentMax = MountaineeringHelper.calculateApparentTemperatureOrNull(
                temp = adjTempMax,
                windSpeed = adjWindSpeedMax,
                humidityPct = rawDailyHumidity
            )
            val dailySummaryRisks = evaluateDailyRisks(
                tempMaxC = adjTempMax,
                tempMinC = adjTempMin,
                apparentMinC = finalApparentMin,
                apparentMaxC = finalApparentMax,
                windSpeedMaxKmh = adjWindSpeedMax,
                windGustMaxKmh = adjWindGustsMax,
                altitudeM = altitude,
                precipitationProbabilityMaxPct = dailyPrecipProbMax,
                precipitationSumMm = dailyPrecipSum,
                snowfallSumCm = dailySnowfallSum,
                weatherCode = wCode,
                uvIndex = resolvedDailyUv,
                humidityPct = rawDailyHumidity
            )
            val mergedDailyRisks = hourlyWorstRisks?.let { mergeDailyRisks(it, dailySummaryRisks) } ?: dailySummaryRisks
            // Hourly night slots report UV SAFE even without an observation.
            // That must not turn an unknown daily UV maximum into a green
            // daytime risk; only all-unknown `null` is neutral here.
            val dailyRisks = if (resolvedDailyUv == null) {
                mergedDailyRisks.copy(uv = null)
            } else mergedDailyRisks

            val analysisReport = finalDailyReport
            val engineDailyRisk = analysisReport?.status?.let { RiskAggregation.of(it) }
            val finalDailyRisk = RiskAggregation.worstOf(engineDailyRisk, dailyRisks.overall)
            val centralDailyWorse = finalDailyRisk != null &&
                (engineDailyRisk == null || finalDailyRisk.severity > engineDailyRisk.severity)
            val centralDailyReason = if (centralDailyWorse) {
                finalDailyRisk?.let { dailyRiskLabelsAt(dailyRisks, it) } ?: ""
            } else ""
            val criticalDailyObservationsComplete =
                analysisReport != null &&
                    !hourlyObservationsIncomplete &&
                    rawTempMax != null && rawTempMin != null &&
                    adjTempMax != null && adjTempMin != null &&
                    finalApparentMin != null && finalApparentMax != null &&
                    rawWindMax != null &&
                    rawGustsMax != null &&
                    adjWindGustsMax != null &&
                    rawDailyWeatherCode != null && rawDailyWeatherCode in 0..99 &&
                    dailyPrecipProbMax != null &&
                    dailyPrecipSum != null &&
                    dailySnowfallSum != null &&
                    dailyRisks.wind != null &&
                    dailyRisks.gust != null &&
                    dailyRisks.temperature != null &&
                    dailyRisks.apparent != null &&
                    dailyRisks.precipitation != null &&
                    dailyRisks.snowfall != null &&
                    dailyRisks.thunder != null
            val effectiveDailyRisk: RiskLevel? = when {
                finalDailyRisk == null -> null
                finalDailyRisk != RiskLevel.SAFE -> finalDailyRisk
                criticalDailyObservationsComplete -> RiskLevel.SAFE
                else -> null
            }

            fun formatDailyTempC(value: Double?): String {
                if (value == null) return "نامشخص"
                val absValue = kotlin.math.abs(value)
                val sign = if (value < 0.0) "-" else ""
                return "\u200E$sign${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", absValue))}"
            }
            val tMaxP = formatDailyTempC(adjTempMax)
            val tMinP = formatDailyTempC(adjTempMin)

            val diurnalSwing = if (adjTempMax != null && adjTempMin != null) {
                (adjTempMax - adjTempMin).coerceAtLeast(0.0)
            } else 0.0
            val diurnalSwingWarning = if (adjTempMax != null && adjTempMin != null && diurnalSwing >= 15.0) {
                "هشدار: نوسان شدید دمای شبانه‌روزی (${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", diurnalSwing))} درجه تفاوت بین روز و شب) - خطر هیپوترمی ناگهانی و لزوم لایه‌بندی زودهنگام لباس و تجهیزات خواب مناسب"
            } else null

            val safetyLabelVal = when (effectiveDailyRisk) {
                RiskLevel.DANGER -> "صعود پرخطر"
                RiskLevel.CAUTION -> "نیازمند احتیاط"
                RiskLevel.SAFE -> "صعود مناسب"
                null -> "داده ناقص"
            }
            val reportDescription = analysisReport?.description
            val centralPrefix = finalDailyRisk
                ?.takeIf { centralDailyWorse && centralDailyReason.isNotEmpty() }
                ?.let { level ->
                    "تحلیل مرکزی: $centralDailyReason در سطح ${dailyRiskLabel(level)} قرار دارد."
                }
            val baseSafetyDescVal = when {
                reportDescription != null && centralPrefix != null ->
                    "تحلیل ایمنی قله: $centralPrefix\n$reportDescription"
                reportDescription != null ->
                    "تحلیل ایمنی قله: $reportDescription"
                centralPrefix != null ->
                    "تحلیل ایمنی قله: $centralPrefix"
                else ->
                    "تحلیل ایمنی قله: ارزیابی کامل موتور ایمنی برای این روز در دسترس نیست."
            }
            val safetyDescVal = if (!criticalDailyObservationsComplete) {
                "داده‌های حیاتی دما، باد، بارش یا وضعیت هوا برای این روز کامل نیست؛ ارزیابی ایمنی قطعی ممکن نیست.\n$baseSafetyDescVal"
            } else baseSafetyDescVal

            CompiledDailyItem(
                index = i,
                dayName = label,
                shamsiDate = shamsi,
                tempMaxPersian = tMaxP,
                tempMinPersian = tMinP,
                rawTempMax = rawTempMax,
                rawTempMin = rawTempMin,
                adjustedTempMaxC = adjTempMax,
                adjustedTempMinC = adjTempMin,
                apparentMinC = finalApparentMin,
                apparentMaxC = finalApparentMax,
                adjustedWindMaxKmh = adjWindSpeedMax,
                adjustedWindGustMaxKmh = adjWindGustsMax,
                resolvedUvMax = resolvedDailyUv,
                precipSumMm = dailyPrecipSum,
                snowfallSumCm = dailySnowfallSum,
                weatherCode = wCode,
                weatherDesc = wDesc,
                worstHourIsDay = worstHourIsDay,
                safetyLabel = safetyLabelVal,
                safetyDescription = safetyDescVal,
                riskLevel = effectiveDailyRisk,
                risks = dailyRisks,
                safeHoursCount = safeHoursCount,
                totalHoursCount = totalHoursCount,
                diurnalSwing = diurnalSwing,
                diurnalSwingWarning = diurnalSwingWarning,
                precipProbMax = dailyPrecipProbMax,
                precipIsSnow = dailyIsSnowEvent
            )
        }
    }

    val filteredItems = remember(compiledItems, effectiveDaysCount) {
        compiledItems.take(effectiveDaysCount)
    }

    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp, start = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "پیش‌بینی و زمان‌بندی روزانه صعود",
                fontWeight = FontWeight.Black,
                fontSize = 14.sp,
                color = getTextColor()
            )
            val elevPersian = remember(altitude) { PersianDateHelper.formatToPersianDigits(altitude) }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isDark) Color(0xFF1B2232) else Color(0xFFE3F2FD),
                border = BorderStroke(1.dp, if (isDark) Color(0xFF3F51B5).copy(alpha = 0.35f) else Color(0xFF90CAF9))
            ) {
                Text(
                    text = "تراز صعود: $elevPersian متر",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) Color(0xFF90CAF9) else Color(0xFF1565C0),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            border = getCardBorderStroke(getAccentColor()),
            colors = CardDefaults.cardColors(
                containerColor = getCardBgColor(Color(0xFF10141D))
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(3, 7, 16).forEach { days ->
                        val isLocked = !isPremium && days > 3
                        val isSelected = effectiveDaysCount == days && !isLocked
                        val label = when (days) {
                            3 -> "۳ روزه"
                            7 -> if (isLocked) "۷ روزه 🔒" else "۷ روزه"
                            else -> if (isLocked) "۱۶ روزه 🔒" else "۱۶ روزه"
                        }
                        val chipBg = if (isSelected) {
                            if (isDark) Color(0xFF1B253D) else Color(0xFFE3F2FD)
                        } else {
                            Color.Transparent
                        }
                        val goldColor = if (isDark) Color(0xFFFFD700) else Color(0xFF9A6A00)
                        val chipText = if (isSelected) {
                            if (isDark) Color(0xFF90CAF9) else Color(0xFF0D47A1)
                        } else if (isLocked) {
                            goldColor.copy(alpha = 0.9f)
                        } else {
                            getTextColor(0.55f)
                        }
                        val chipBorder = if (isSelected) {
                            BorderStroke(1.2.dp, if (isDark) Color(0xFF3F51B5).copy(alpha = 0.85f) else Color(0xFF2196F3))
                        } else if (isLocked) {
                            BorderStroke(1.dp, goldColor.copy(alpha = 0.35f))
                        } else {
                            BorderStroke(1.dp, getTextColor(0.08f))
                        }

                        Surface(
                            onClick = { 
                                if (isLocked) {
                                    viewModel.triggerBilling(true)
                                } else {
                                    onDaysCountChanged(days)
                                    expandedIndex = null
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp)),
                            shape = RoundedCornerShape(12.dp),
                            color = chipBg,
                            border = chipBorder
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected || isLocked) FontWeight.Black else FontWeight.Bold,
                                color = chipText,
                                modifier = Modifier.padding(vertical = 8.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                filteredItems.forEach { item ->
                    val i = item.index
                    val isExpanded = expandedIndex == i
                    val itemTone = RiskPalette.tone(item.riskLevel, isDark)

                    val animatedBgColor by androidx.compose.animation.animateColorAsState(
                        targetValue = if (isExpanded) {
                            if (isDark) Color.White.copy(alpha = 0.035f) else Color.Black.copy(alpha = 0.025f)
                        } else {
                            Color.Transparent
                        },
                        label = "daily_item_bg"
                    )

                    val animatedBorderColor by androidx.compose.animation.animateColorAsState(
                        targetValue = if (isExpanded) {
                            if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.06f)
                        } else {
                            Color.Transparent
                        },
                        label = "daily_item_border"
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(animatedBgColor)
                            .then(
                                if (isExpanded) {
                                    Modifier.border(
                                        width = 1.dp,
                                        color = animatedBorderColor,
                                        shape = RoundedCornerShape(18.dp)
                                    )
                                } else {
                                    Modifier
                                }
                            )
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null
                            ) {
                                expandedIndex = if (isExpanded) null else i
                            }
                            .padding(vertical = 4.dp)
                            .animateContentSize()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // ستون روز و تاریخ — عرض ثابت تا ستون‌های بعدی در همه ردیف‌ها هم‌تراز بمانند
                            Column(modifier = Modifier.width(62.dp)) {
                                Text(
                                    text = item.dayName,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = getTextColor(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.shamsiDate,
                                    fontSize = 10.5.sp,
                                    color = getTextColor(0.5f),
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            // وضعیت هوا در دو خط کامل + احتمال بارش همیشه‌نمایان (حتی ۰٪)
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(itemTone.container)
                                        .border(BorderStroke(1.2.dp, itemTone.border), RoundedCornerShape(8.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = WeatherCodeHelper.getIcon(item.weatherCode, item.worstHourIsDay),
                                        contentDescription = WeatherCodeHelper.getDescription(item.weatherCode, item.worstHourIsDay),
                                        tint = itemTone.tint,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(7.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.weatherDesc,
                                        fontSize = 11.5.sp,
                                        lineHeight = 15.sp,
                                        color = getTextColor(0.9f),
                                        minLines = 2,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    val probValue = item.precipProbMax
                                    val probActive = (probValue ?: 0) > 0
                                    val probColor = if (probValue != null) {
                                        getPrecipitationAccentColor(probActive, item.precipIsSnow)
                                    } else {
                                        getTextColor(0.45f)
                                    }
                                    val probType = when {
                                        item.precipIsSnow -> "برف"
                                        item.weatherCode !in 0..99 -> null
                                        else -> "باران"
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(100),
                                        color = if (probActive) {
                                            probColor.copy(alpha = if (isDark) 0.11f else 0.07f)
                                        } else {
                                            if (isDark) Color.White.copy(alpha = 0.03f) else Color.Black.copy(alpha = 0.025f)
                                        },
                                        border = BorderStroke(
                                            0.8.dp,
                                            if (probActive) probColor.copy(alpha = 0.32f) else getTextColor(0.08f)
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (item.weatherCode in 0..99) {
                                                    WeatherCodeHelper.getPrecipitationTypeIcon(
                                                        weatherCode = item.weatherCode,
                                                        temperatureC = null,
                                                        snowOverride = item.precipIsSnow
                                                    )
                                                } else {
                                                    WeatherMetricIcons.Cloud
                                                },
                                                contentDescription = when {
                                                    item.weatherCode !in 0..99 -> "وضعیت بارش نامشخص"
                                                    item.precipIsSnow -> "احتمال بارش برف"
                                                    else -> "احتمال بارش باران"
                                                },
                                                tint = probColor,
                                                modifier = Modifier.size(9.dp)
                                            )
                                            Text(
                                                text = when {
                                                    probValue != null && probType != null ->
                                                        "احتمال بارش $probType ٪${PersianDateHelper.formatToPersianDigits(probValue)}"
                                                    probValue != null ->
                                                        "احتمال بارش ٪${PersianDateHelper.formatToPersianDigits(probValue)}"
                                                    probType != null ->
                                                        "احتمال بارش $probType نامشخص"
                                                    else -> "احتمال بارش نامشخص"
                                                },
                                                fontSize = 8.sp,
                                                fontWeight = if (probValue != null) FontWeight.Black else FontWeight.Medium,
                                                color = if (probValue != null) probColor else getTextColor(0.55f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(6.dp))

                            // کمینه/بیشینه به‌صورت عمودی؛ فضای آزادشده به توضیح کامل وضعیت هوا می‌رسد
                            Column(
                                modifier = Modifier.width(46.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = item.adjustedTempMaxC?.let { "${item.tempMaxPersian}°" } ?: "—",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 12.5.sp,
                                    color = if (isDark) Color(0xFFFF8A65) else Color(0xFFD84315),
                                    maxLines = 1
                                )
                                Text(
                                    text = item.adjustedTempMinC?.let { "${item.tempMinPersian}°" } ?: "—",
                                    fontSize = 11.sp,
                                    color = if (isDark) Color(0xFF90CAF9) else Color(0xFF1565C0),
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Icon(
                                    imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Expand Status",
                                    tint = getTextColor(0.3f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        if (isExpanded) {
                            DailyDetailExpandablePanel(
                                daily = daily,
                                index = i,
                                altitude = altitude,
                                mountain = mountain,
                                apiUtcOffsetSeconds = apiUtcOffsetSeconds,
                                item = item
                            )
                        }
                    }

                    if (item.index != filteredItems.lastOrNull()?.index) {
                        HorizontalDivider(
                            color = getTextColor(0.06f),
                            thickness = 1.dp,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                    }
                }
            }
        }
    }
}
}

data class DailyDetailStats(
    val windSpeedMax: Double?,
    val windGustsMax: Double?,
    val windDirStr: String,
    val precipProbMax: Int?,
    val uvMax: Double?,
    val appMin: Double?,
    val appMax: Double?,
    val precipSum: Double?,
    val snowfallSum: Double?,
    val sunriseTime: String,
    val sunsetTime: String,
    val moonName: String,
    val moonEmoji: String,
    val moonIllum: Double,
    val moonAvailable: Boolean = false,
    val moonriseTime: String,
    val moonsetTime: String,
    val alpineStart: String,
    val descentDeadline: String,
    val safetyStatus: String,
    val safetyDescription: String,
    val climbMoonAltitude: Double,
    val climbEffectiveIllum: Double,
    val weatherCode: Int = 0,
    val isSnowEvent: Boolean = false,
    val daylightDuration: String = "—",
    val alpineStartTime: String = "—",
    val alpineStartEndTime: String = "—",
    val alpineDeadlineTime: String = "—",
    val alpineConservative: Boolean = false,
    val descentUrgent: Boolean = false,
    val alpineRiskLevel: RiskLevel? = null,
    val descentRiskLevel: RiskLevel? = null
)

private fun averageHourlyHumidityForDate(
    hourly: com.example.data.remote.HourlyData?,
    dateStr: String
): Double? {
    if (hourly == null || dateStr.isEmpty()) return null
    val start = hourly.time.indexOfFirst { it.startsWith(dateStr) }
    if (start == -1) return null
    val humidityList = hourly.relativeHumidity2m ?: return null
    var sum = 0.0
    var count = 0
    val end = minOf(start + 24, hourly.time.size, humidityList.size)
    for (idx in start until end) {
        val rh = MountaineeringHelper.sanitizeHumidityOrNull(humidityList.getOrNull(idx))
        if (rh != null) {
            sum += rh
            count++
        }
    }
    return if (count > 0) sum / count else null
}

@Composable
fun DailyDetailExpandablePanel(
    daily: com.example.data.remote.DailyData,
    index: Int,
    altitude: Int,
    mountain: com.example.data.local.MountainEntity,
    apiUtcOffsetSeconds: Int? = null,
    item: CompiledDailyItem
) {
    val stats = remember(daily, index, altitude, mountain, item, apiUtcOffsetSeconds) {
        val windDirDegVal = daily.windDirection10mDominant?.getOrNull(index)
            ?.takeIf { it.isFinite() }
        val windDirStrVal = windDirDegVal?.let {
            MountaineeringHelper.getWindDirectionPersian(it)
        } ?: "نامشخص"

        val dateStr = daily.time.getOrNull(index) ?: ""
        // همراستا با کارت دیسپچ نجومی: اولویت با متادیتای DST-aware پاسخ Open-Meteo
        // (resolvePeakOffset)؛ جدول اسم/مختصات فقط fallback است.
        val peakOffsetHours = com.example.ui.util.AstronomicalCalculator.resolvePeakOffset(
            apiUtcOffsetSeconds = apiUtcOffsetSeconds,
            name = mountain.name,
            latitude = mountain.latitude,
            longitude = mountain.longitude
        )
        val parsedDate = parseIsoDateUtc(dateStr, 12, 0, 0)
        val sunTimesUTC = parsedDate?.let { date ->
            try {
                com.example.ui.util.AstronomicalCalculator.calculateSunriseSunsetUTC(
                    latitude = mountain.latitude,
                    longitude = mountain.longitude,
                    elevation = altitude.toDouble(),
                    date = date
                )
            } catch (e: Exception) {
                null
            }
        }

        val sunriseTimeVal: String
        val sunsetTimeVal: String
        val alpineStartVal: String
        val descentDeadlineVal: String
        val daylightDurationVal: String
        val alpineStartTimeVal: String
        val alpineStartEndTimeVal: String
        val alpineDeadlineTimeVal: String
        val alpineConservativeVal: Boolean
        val descentUrgentVal: Boolean
        val alpineRiskLevelVal: RiskLevel?
        val descentRiskLevelVal: RiskLevel?

        val riseUTC = sunTimesUTC?.sunriseUTC?.takeIf { it.isFinite() }
        val setUTC = sunTimesUTC?.sunsetUTC?.takeIf { it.isFinite() }
        if (
            sunTimesUTC != null &&
            !sunTimesUTC.isAlwaysBelow &&
            !sunTimesUTC.isAlwaysAbove &&
            riseUTC != null &&
            setUTC != null
        ) {
            val peakSunriseHour = ((riseUTC + peakOffsetHours) % 24.0 + 24.0) % 24.0
            val peakSunsetHour = ((setUTC + peakOffsetHours) % 24.0 + 24.0) % 24.0
            val formattedSunrise = com.example.ui.util.AstronomicalCalculator.formatFractionalHour(peakSunriseHour)
            val formattedSunset = com.example.ui.util.AstronomicalCalculator.formatFractionalHour(peakSunsetHour)
            sunriseTimeVal = "\u200E" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(formattedSunrise)
            sunsetTimeVal = "\u200E" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(formattedSunset)

            // مدت روشنایی روز برای نمایش ساختاریافته در کارت نور روز
            val daylightHours = ((setUTC - riseUTC) % 24.0 + 24.0) % 24.0
            val daylightTotalMinutes = kotlin.math.round(daylightHours * 60.0).toInt()
            daylightDurationVal = if (daylightTotalMinutes <= 0) {
                "—"
            } else {
                val dh = daylightTotalMinutes / 60
                val dm = daylightTotalMinutes % 60
                "${com.example.ui.util.PersianDateHelper.formatToPersianDigits(dh)} ساعت و ${com.example.ui.util.PersianDateHelper.formatToPersianDigits(dm)} دقیقه"
            }

            // هم‌راستا با alpineReport و کارت آماری: تعریف استاندارد پنجره آلپاین
            // = طلوع −۲ / غروب −۴. (پیش‌تر −۳/−۶ بود و ساعت شروع/پایان را ۱ ساعت
            // با کارت «پنجره طلایی صعود ایمن» دومی می‌کرد؛ حالا یکسان است.)
            val alpineStartHour = (peakSunriseHour - 2.0 + 24.0) % 24.0
            val alpineEndHour = (peakSunsetHour - 4.0 + 24.0) % 24.0
            val formattedAlpineStart = com.example.ui.util.AstronomicalCalculator.formatFractionalHour(alpineStartHour)
            val formattedAlpineEnd = com.example.ui.util.AstronomicalCalculator.formatFractionalHour(alpineEndHour)
            val alpineStartP = "\u200E" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(formattedAlpineStart)
            val alpineEndP = "\u200E" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(formattedAlpineEnd)
            val alpineMoveEndP = "\u200E" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(
                com.example.ui.util.AstronomicalCalculator.formatFractionalHour((alpineStartHour + 1.5) % 24.0)
            )

            alpineStartTimeVal = alpineStartP
            alpineStartEndTimeVal = alpineMoveEndP
            alpineDeadlineTimeVal = alpineEndP
            val alpineHazards = listOfNotNull(
                item.risks.wind,
                item.risks.gust,
                item.risks.temperature,
                item.risks.apparent,
                item.risks.precipitation,
                item.risks.snowfall,
                item.risks.thunder,
                item.risks.freezing
            )
            val alpineUrgentHazards = listOfNotNull(
                item.risks.wind,
                item.risks.gust,
                item.risks.precipitation,
                item.risks.snowfall,
                item.risks.thunder,
                item.risks.freezing
            )
            alpineRiskLevelVal = if (item.riskLevel == null) {
                null
            } else {
                RiskAggregation.worstOf(alpineHazards)
            }
            descentRiskLevelVal = if (item.riskLevel == null) {
                null
            } else {
                RiskAggregation.worstOf(alpineUrgentHazards)
            }
            alpineConservativeVal = alpineRiskLevelVal?.isAtLeast(RiskLevel.CAUTION) == true
            descentUrgentVal = descentRiskLevelVal?.isAtLeast(RiskLevel.CAUTION) == true

            if (alpineRiskLevelVal == null) {
                alpineStartVal = "ریسک ناپایداری نامشخص: بازه $alpineStartP الی $alpineMoveEndP؛ ارزیابی ریسک کامل نیست"
            } else if (alpineConservativeVal) {
                alpineStartVal = "شروع محافظه‌کارانه: $alpineStartP الی $alpineMoveEndP (تأخیر به دلیل ناپایداری‌های جوی تراز صعود)"
            } else {
                alpineStartVal = "زمان طلایی حرکت آلپاین: $alpineStartP الی $alpineMoveEndP بامداد (حرکت زودهنگام استاندارد)"
            }

            if (descentRiskLevelVal == null) {
                descentDeadlineVal = "ریسک ناپایداری نامشخص: بازه فرود تا $alpineEndP؛ ارزیابی ریسک کامل نیست"
            } else if (descentUrgentVal) {
                descentDeadlineVal = "ضرب‌الاجل بازگشت: ساعت $alpineEndP صبح (تضمین فرود قبل از ناپایداری‌های ظهرگاهی)"
            } else {
                descentDeadlineVal = "بازه فرود ایمن نهایی: قبل از ساعت $alpineEndP ظهر (ضرب‌الاجل جبهه هوا و طوفان حرارتی)"
            }
        } else {
            val polarDay = sunTimesUTC?.isAlwaysAbove == true
            val sunUnavailableMsg = "اطلاعات نجومی در دسترس نیست"
            sunriseTimeVal = if (polarDay) "دائم" else sunUnavailableMsg
            sunsetTimeVal = if (polarDay) "دائم" else sunUnavailableMsg
            alpineStartVal = if (polarDay) "شروع حرکت بر اساس شرایط صخره‌ای" else sunUnavailableMsg
            descentDeadlineVal = if (polarDay) "بازه فرود آزاد" else sunUnavailableMsg
            daylightDurationVal = "—"
            alpineStartTimeVal = "—"
            alpineStartEndTimeVal = "—"
            alpineDeadlineTimeVal = "—"
            alpineConservativeVal = false
            descentUrgentVal = false
            alpineRiskLevelVal = null
            descentRiskLevelVal = null
        }

        var moonNameVal = "فاز ماه نامشخص"
        var moonEmojiVal = "—"
        var moonIllumVal = Double.NaN
        var moonriseVal = "نامشخص"
        var moonsetVal = "نامشخص"
        var climbMoonAltitudeVal = Double.NaN
        var climbEffectiveIllumVal = Double.NaN
        var moonAvailableVal = false
        val offsetMinutes = kotlin.math.round(peakOffsetHours * 60.0).toInt()
        fun shiftUtcDate(dateStr: String, hour: Int, minute: Int, second: Int): java.util.Date? {
            val base = parseIsoDateUtc(dateStr, hour, minute, second) ?: return null
            return java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
                time = base
                add(java.util.Calendar.MINUTE, -offsetMinutes)
            }.time
        }
        fun markLunarUnavailable() {
            moonAvailableVal = false
            moonNameVal = "فاز ماه نامشخص"
            moonEmojiVal = "—"
            moonIllumVal = Double.NaN
            moonriseVal = "نامشخص"
            moonsetVal = "نامشخص"
            climbMoonAltitudeVal = Double.NaN
            climbEffectiveIllumVal = Double.NaN
        }
        val parsedDateEndOfDay = shiftUtcDate(dateStr, 23, 59, 59)
        val localClimbingDate = shiftUtcDate(dateStr, 2, 0, 0)
        if (parsedDateEndOfDay != null && localClimbingDate != null) {
            try {
                val details = com.example.ui.util.AstronomicalCalculator.getLunarDetails(
                    latitude = mountain.latitude,
                    longitude = mountain.longitude,
                    elevation = altitude.toDouble(),
                    date = parsedDateEndOfDay,
                    tzOffset = peakOffsetHours
                )
                val moonriseUTC = details.moonTimes.moonriseUTC
                val moonsetUTC = details.moonTimes.moonsetUTC
                val localRise = moonriseUTC?.let { ((it + peakOffsetHours) % 24.0 + 24.0) % 24.0 }
                val localSet = moonsetUTC?.let { ((it + peakOffsetHours) % 24.0 + 24.0) % 24.0 }
                val hasValidMoonTimes = when {
                    details.moonTimes.isAlwaysAbove && details.moonTimes.isAlwaysBelow -> false
                    details.moonTimes.isAlwaysAbove || details.moonTimes.isAlwaysBelow -> true
                    else -> {
                        val r = moonriseUTC
                        val s = moonsetUTC
                        r != null && s != null && r.isFinite() && s.isFinite() &&
                            r in 0.0..24.0 && s in 0.0..24.0 &&
                            localRise?.isFinite() == true && localSet?.isFinite() == true
                    }
                }
                val riseStr = if (details.moonTimes.isAlwaysAbove) {
                    "دائم"
                } else if (details.moonTimes.isAlwaysBelow) {
                    "--:--"
                } else {
                    com.example.ui.util.AstronomicalCalculator.formatFractionalHour(localRise)
                }
                val setStr = if (details.moonTimes.isAlwaysAbove) {
                    "دائم"
                } else if (details.moonTimes.isAlwaysBelow) {
                    "--:--"
                } else {
                    com.example.ui.util.AstronomicalCalculator.formatFractionalHour(localSet)
                }

                // Calculate moon state at 2:00 AM local time of this day (peak night climbing hour)
                val climbMoonAltitude = com.example.ui.util.AstronomicalCalculator.getMoonAltitude(
                    latitude = mountain.latitude,
                    longitude = mountain.longitude,
                    elevation = altitude.toDouble(),
                    date = localClimbingDate
                )

                val climbDetails = com.example.ui.util.AstronomicalCalculator.getLunarDetails(
                    latitude = mountain.latitude,
                    longitude = mountain.longitude,
                    elevation = altitude.toDouble(),
                    date = localClimbingDate,
                    tzOffset = peakOffsetHours
                )

                val climbIsAbove = com.example.ui.util.AstronomicalCalculator.isMoonAboveHorizon(
                    latitude = mountain.latitude,
                    longitude = mountain.longitude,
                    elevation = altitude.toDouble(),
                    date = localClimbingDate
                )
                val climbEffectiveIllum = if (climbIsAbove && climbMoonAltitude.isFinite()) {
                    val altRad = Math.toRadians(climbMoonAltitude)
                    val factor = Math.sin(altRad).coerceIn(0.0, 1.0)
                    if (climbDetails.illuminationPercent.isFinite()) {
                        climbDetails.illuminationPercent * factor
                    } else {
                        Double.NaN
                    }
                } else {
                    0.0
                }
                val lunarValid = details.phaseName.isNotBlank() &&
                    details.phaseSymbol.isNotBlank() &&
                    details.illuminationPercent.isFinite() && details.illuminationPercent in 0.0..100.0 &&
                    details.ageDays.isFinite() && details.ageDays in 0.0..31.0 &&
                    climbDetails.phaseName.isNotBlank() &&
                    climbDetails.phaseSymbol.isNotBlank() &&
                    climbDetails.illuminationPercent.isFinite() && climbDetails.illuminationPercent in 0.0..100.0 &&
                    climbDetails.ageDays.isFinite() && climbDetails.ageDays in 0.0..31.0 &&
                    climbMoonAltitude.isFinite() && climbMoonAltitude in -90.0..90.0 &&
                    climbEffectiveIllum.isFinite() && climbEffectiveIllum in 0.0..100.0 &&
                    hasValidMoonTimes
                if (lunarValid) {
                    moonAvailableVal = true
                    moonNameVal = details.phaseName
                    moonEmojiVal = details.phaseSymbol
                    moonIllumVal = details.illuminationPercent
                    moonriseVal = if (riseStr == "دائم" || riseStr.contains("-")) riseStr else "\u200E" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(riseStr)
                    moonsetVal = if (setStr == "دائم" || setStr.contains("-")) setStr else "\u200E" + com.example.ui.util.PersianDateHelper.formatToPersianDigits(setStr)
                    climbMoonAltitudeVal = climbMoonAltitude
                    climbEffectiveIllumVal = climbEffectiveIllum
                } else {
                    markLunarUnavailable()
                }
            } catch (e: Exception) {
                markLunarUnavailable()
            }
        } else {
            markLunarUnavailable()
        }

        DailyDetailStats(
            windSpeedMax = item.adjustedWindMaxKmh,
            windGustsMax = item.adjustedWindGustMaxKmh,
            windDirStr = windDirStrVal,
            precipProbMax = item.precipProbMax,
            uvMax = item.resolvedUvMax,
            appMin = item.apparentMinC,
            appMax = item.apparentMaxC,
            precipSum = item.precipSumMm,
            snowfallSum = item.snowfallSumCm,
            sunriseTime = sunriseTimeVal,
            sunsetTime = sunsetTimeVal,
            moonName = moonNameVal,
            moonEmoji = moonEmojiVal,
            moonIllum = moonIllumVal,
            moonAvailable = moonAvailableVal,
            moonriseTime = moonriseVal,
            moonsetTime = moonsetVal,
            alpineStart = alpineStartVal,
            descentDeadline = descentDeadlineVal,
            safetyStatus = item.safetyLabel,
            safetyDescription = item.safetyDescription,
            climbMoonAltitude = climbMoonAltitudeVal,
            climbEffectiveIllum = climbEffectiveIllumVal,
            weatherCode = item.weatherCode,
            isSnowEvent = item.precipIsSnow,
            daylightDuration = daylightDurationVal,
            alpineStartTime = alpineStartTimeVal,
            alpineStartEndTime = alpineStartEndTimeVal,
            alpineDeadlineTime = alpineDeadlineTimeVal,
            alpineConservative = alpineConservativeVal,
            descentUrgent = descentUrgentVal,
            alpineRiskLevel = alpineRiskLevelVal,
            descentRiskLevel = descentRiskLevelVal
        )
    }

    val isDark = MaterialTheme.colorScheme.background.isDark
    val safetyTone = RiskPalette.tone(item.riskLevel, isDark)

    fun metricStatusForValue(hasValue: Boolean, risk: RiskLevel?): MetricStatus {
        // Unknown daily aggregate values must not show a green SAFE badge just
        // because a partial hour contributed a SAFE risk. Real warnings from
        // available hours are still surfaced.
        val displayRisk = when {
            hasValue -> risk
            risk == RiskLevel.CAUTION || risk == RiskLevel.DANGER -> risk
            else -> null
        }
        return getMetricStatus(displayRisk, isDark)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp, top = 4.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(safetyTone.container, RoundedCornerShape(12.dp))
                .border(1.dp, safetyTone.border, RoundedCornerShape(12.dp))
                .padding(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(RoundedCornerShape(100))
                        .background(safetyTone.tint)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stats.safetyStatus,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = safetyTone.tint
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stats.safetyDescription,
                fontSize = 9.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Medium,
                color = getTextColor(0.8f)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Grid of 6 metrics (2 columns, 3 rows) — هر جفت کارت هم‌ارتفاع و با ساختار یکسان
        val validWindSpeedMax = stats.windSpeedMax?.takeIf { it.isFinite() && it >= 0.0 && it <= 350.0 }
        val validWindGustsMax = stats.windGustsMax?.takeIf { it.isFinite() && it >= 0.0 && it <= 350.0 }
        val validPrecipProbMax = stats.precipProbMax?.takeIf { it in 0..100 }
        val validPrecipSum = stats.precipSum?.takeIf { it.isFinite() && it >= 0.0 && it <= 500.0 }
        val validSnowfallSum = stats.snowfallSum?.takeIf { it.isFinite() && it >= 0.0 && it <= 500.0 }
        val validUvMax = stats.uvMax?.takeIf { it.isFinite() && it >= 0.0 && it <= 25.0 }
        val validAppMin = stats.appMin?.takeIf { it.isFinite() && it >= -90.0 && it <= 60.0 }
        val validAppMax = stats.appMax?.takeIf { it.isFinite() && it >= -90.0 && it <= 60.0 }

        val windStatus = metricStatusForValue(validWindSpeedMax != null, item.risks.wind)

        val isFreezingRain = stats.weatherCode in listOf(56, 57, 66, 67) || item.risks.isFreezingRain
        val precipTypeLabel = when {
            stats.isSnowEvent -> "برف"
            stats.weatherCode in 0..99 -> "باران"
            else -> null
        }
        val precipTypeSuffix = precipTypeLabel?.let { " $it" } ?: ""
        val precipLevel: RiskLevel? = if (isFreezingRain) {
            RiskLevel.DANGER
        } else {
            RiskPolicy.precipitationOrNull(
                probabilityPct = stats.precipProbMax,
                amountMm = stats.precipSum,
                isFreezingRain = false,
                period = RiskPolicy.Period.DAILY
            )
        }
        val precipStatus = metricStatusForValue(
            validPrecipProbMax != null && validPrecipSum != null,
            precipLevel
        )
        val precipChanceSubtitle = when {
            isFreezingRain -> "هشدار بحرانی: باران یخ‌زده"
            precipLevel == RiskLevel.DANGER ->
                if ((validPrecipProbMax ?: -1) >= 80) "احتمال بسیار بالای بارش$precipTypeSuffix"
                else "حجم بالای بارش$precipTypeSuffix"
            precipLevel == RiskLevel.CAUTION ->
                if ((validPrecipProbMax ?: -1) >= 40) "احتمال متوسط بارش$precipTypeSuffix"
                else "حجم قابل توجه بارش$precipTypeSuffix"
            stats.precipProbMax == null || validPrecipProbMax == null -> "داده احتمال بارش نامشخص است"
            validPrecipSum == null -> "داده حجم بارش نامشخص است؛ ارزیابی کامل ممکن نیست"
            validPrecipProbMax > 0 -> "احتمال کم بارش$precipTypeSuffix"
            else -> "بارش$precipTypeSuffix پیش‌بینی نشده"
        }

        val rainLevel: RiskLevel? = if (isFreezingRain) {
            RiskLevel.DANGER
        } else {
            RiskPolicy.precipitationOrNull(
                probabilityPct = stats.precipProbMax,
                amountMm = stats.precipSum,
                isFreezingRain = false,
                period = RiskPolicy.Period.DAILY
            )
        }
        val rainStatus = metricStatusForValue(
            validPrecipProbMax != null && validPrecipSum != null,
            rainLevel
        )
        val precipValue = validPrecipSum?.let {
            "\u200E${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", it))} میلی‌متر"
        } ?: "نامشخص"

        val appStatus = metricStatusForValue(
            validAppMin != null && validAppMax != null,
            item.risks.apparent
        )
        fun formatSignedApparent(value: Double?): String? {
            if (value == null || !value.isFinite() || value < -90.0 || value > 60.0) return null
            val absValue = kotlin.math.abs(value)
            val sign = if (value < 0.0) "-" else if (value > 0.0) "+" else ""
            return "\u200E$sign${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", absValue))}"
        }
        val appMinP = formatSignedApparent(validAppMin)
        val appMaxP = formatSignedApparent(validAppMax)
        val appValue = if (appMinP != null && appMaxP != null) "$appMinP° الی $appMaxP°" else "نامشخص"
        val appSubtitle = if (appMinP == null || appMaxP == null) {
            "داده کافی برای محاسبه سرمای حسی نیست"
        } else {
            "سرمای موثر ناشی از سرعت باد"
        }

        val uvStatus = metricStatusForValue(validUvMax != null, item.risks.uv)
        val uvValue = validUvMax?.let {
            "\u200E${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", it))} UVI"
        } ?: "نامشخص"
        val uvSubtitle = validUvMax?.let { uv ->
            when {
                uv <= 0.0 -> "بدون تابش خورشیدی (شب)"
                uv >= 11.0 -> "فرابحرانی (خطر پوست و چشم)"
                uv >= 8.0 -> "بسیار زیاد (برف‌کوری شدید)"
                uv >= 6.0 -> "زیاد (عینک Cat 3/4 و کلاه)"
                uv >= 3.0 -> "متوسط (عینک آفتابی کوه)"
                else -> "کم و ایمن (Low)"
            }
        } ?: "داده تابش فرابنفش نامشخص است"

        val rawSnowLevel = item.risks.snowfall
        val snowLevel: RiskLevel? =
            if (validSnowfallSum != null) rawSnowLevel
            else rawSnowLevel?.takeIf { it != RiskLevel.SAFE }
        val snowStatus = metricStatusForValue(validSnowfallSum != null, snowLevel)
        val snowValue = validSnowfallSum?.let {
            "\u200E${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", it))} سانتی‌متر"
        } ?: "نامشخص"

        val windValue = validWindSpeedMax?.let {
            "${PersianDateHelper.formatToPersianDigits(it.toInt())} ک.م/س"
        } ?: "نامشخص"
        val gustValue = validWindGustsMax?.let {
            PersianDateHelper.formatToPersianDigits(it.toInt())
        } ?: "نامشخص"
        val windDirLabel = stats.windDirStr.takeIf { it.isNotBlank() } ?: "نامشخص"
        val windSubtitle = "تندباد: $gustValue | جهت: $windDirLabel"

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DailyMetricBadge(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    icon = WeatherMetricIcons.Wind,
                    title = "سرعت و جهت باد قله",
                    value = windValue,
                    subtitle = windSubtitle,
                    tint = windStatus.tint,
                    statusBg = windStatus.bg,
                    statusBorder = windStatus.border
                )
                DailyMetricBadge(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    icon = if (stats.weatherCode in 0..99) {
                        WeatherCodeHelper.getPrecipitationTypeIcon(
                            weatherCode = stats.weatherCode,
                            snowOverride = stats.isSnowEvent
                        )
                    } else {
                        WeatherMetricIcons.Cloud
                    },
                    title = "احتمال بارش$precipTypeSuffix",
                    value = validPrecipProbMax?.let { "٪${PersianDateHelper.formatToPersianDigits(it)}" } ?: "نامشخص",
                    subtitle = precipChanceSubtitle,
                    tint = precipStatus.tint,
                    statusBg = precipStatus.bg,
                    statusBorder = precipStatus.border
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DailyMetricBadge(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    icon = WeatherMetricIcons.Rain,
                    title = "ارتفاع بارش مایع (باران)",
                    value = precipValue,
                    subtitle = if (isFreezingRain) {
                        "هشدار بحرانی: باران یخ‌زده و لایه یخی"
                    } else {
                        when (rainLevel) {
                            RiskLevel.DANGER -> "ریسک بالای گل‌ولای و سیلاب"
                            RiskLevel.CAUTION -> "بارش قابل توجه و لغزندگی مسیر"
                            RiskLevel.SAFE -> "بارش مایع موثر ثبت نشده"
                            null -> "داده بارش مایع نامشخص است"
                        }
                    },
                    tint = rainStatus.tint,
                    statusBg = rainStatus.bg,
                    statusBorder = rainStatus.border
                )
                DailyMetricBadge(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    icon = WeatherMetricIcons.WindChill,
                    title = "سرمای حسی قله (سوزباد)",
                    value = appValue,
                    subtitle = appSubtitle,
                    tint = appStatus.tint,
                    statusBg = appStatus.bg,
                    statusBorder = appStatus.border
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DailyMetricBadge(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    icon = WeatherMetricIcons.Sun,
                    title = "شدت فرابنفش تراز نهایی",
                    value = uvValue,
                    subtitle = uvSubtitle,
                    tint = uvStatus.tint,
                    statusBg = uvStatus.bg,
                    statusBorder = uvStatus.border
                )
                DailyMetricBadge(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    icon = WeatherMetricIcons.Snowfall,
                    title = "انباشت برف تازه قله",
                    value = snowValue,
                    subtitle = when (snowLevel) {
                        RiskLevel.DANGER -> "ریسک بالای سقوط بهمن"
                        RiskLevel.CAUTION -> "نشست برف و لغزندگی حرکت"
                        RiskLevel.SAFE -> "شرایط نرمال پوشش برف مسیر"
                        null -> "داده برف تازه نامشخص است"
                    },
                    tint = snowStatus.tint,
                    statusBg = snowStatus.bg,
                    statusBorder = snowStatus.border
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Bottom linear strips with extended/beautiful data (Sunrise/sunset, moon phase and alpine golden windows)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. Daylight & Sun Windows (Structured slate style)
            SunlightWindowPanel(
                sunrise = stats.sunriseTime,
                sunset = stats.sunsetTime,
                daylightDuration = stats.daylightDuration,
                tint = if (isDark) Color(0xFFE2E8F0) else Color(0xFF1E293B),
                bg = if (isDark) Color(0xFF1E293B).copy(alpha = 0.5f) else Color(0xFFF1F5F9),
                border = BorderStroke(1.dp, if (isDark) Color(0xFF334155).copy(alpha = 0.3f) else Color(0xFFE2E8F0)),
                iconTint = if (isDark) Color(0xFF94A3B8) else Color(0xFF475569),
                isDark = isDark
            )

            // 2. Night Atmosphere & Moon Tracking (Beautiful Lunar Slate Style with Dynamic Climbing Brightness)
            val moonIsAvailable = stats.moonAvailable
            val validMoonIllum = stats.moonIllum.takeIf {
                moonIsAvailable && it.isFinite() && it in 0.0..100.0
            }
            val validClimbIllum = stats.climbEffectiveIllum.takeIf {
                moonIsAvailable && it.isFinite() && it in 0.0..100.0
            }
            val validMoonAltitude = stats.climbMoonAltitude.takeIf {
                moonIsAvailable && it.isFinite() && it in -90.0..90.0
            }
            val effectiveIllumFormatted = validClimbIllum?.let {
                "\u200E${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", it))}"
            } ?: "نامشخص"
            val rawIllumFormatted = validMoonIllum?.let {
                "\u200E${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", it))}"
            } ?: "نامشخص"
            val moonAltitudeFormatted = validMoonAltitude?.let { altitudeValue ->
                val absMoonAlt = kotlin.math.abs(altitudeValue)
                val moonAltSign = if (altitudeValue < 0.0) "-" else ""
                "\u200E$moonAltSign${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", absMoonAlt))}"
            } ?: "نامشخص"

            val moonAboveHorizon = validMoonAltitude?.let { it >= 0.0 } == true

            val moonAdvisoryText = when {
                !moonIsAvailable || validMoonAltitude == null || validClimbIllum == null ->
                    "اطلاعات نجومی ماه در دسترس نیست؛ برای حرکت شبانه هدلامپ پرقدرت و مسیریاب آفلاین الزامی است."
                moonAboveHorizon -> {
                    if (validClimbIllum >= 45.0) {
                        "مهتاب درخشان؛ دید محیطی مناسب روی یخچال‌ها. برای احتیاط باتری هدلامپ را همراه داشته باشید."
                    } else {
                        "مهتاب ضعیف؛ جزئیات دوردست تشخیص‌پذیر نیست. هدلامپ پرقدرت و مسیریاب آفلاین الزامی است."
                    }
                }
                else -> "تاریکی مطلق کوهستان؛ هدلامپ بالای ۳۰۰ لومن و باتری پشتیبان الزامی است."
            }

            MoonAtmospherePanel(
                moonName = stats.moonName,
                moonEmoji = stats.moonEmoji,
                moonIllumination = rawIllumFormatted,
                moonAvailable = stats.moonAvailable,
                moonrise = stats.moonriseTime,
                moonset = stats.moonsetTime,
                moonAltitudeText = moonAltitudeFormatted,
                effectiveIllumination = effectiveIllumFormatted,
                isMoonAboveHorizon = moonAboveHorizon,
                advisory = moonAdvisoryText,
                tint = if (isDark) Color(0xFFC7D2FE) else Color(0xFF3F51B5),
                bg = if (isDark) Color(0xFF131A2D) else Color(0xFFECF0FA),
                border = BorderStroke(1.dp, if (isDark) Color(0xFF818CF8).copy(alpha = 0.15f) else Color(0xFFC5CAE9)),
                isDark = isDark
            )

            // 3. Alpine Start & Turnaround Windows (Dynamic Warning/Safety Adaptive Style)
            val hasAlpineWindow = stats.alpineStartTime != "—" &&
                stats.alpineStartEndTime != "—" &&
                stats.alpineDeadlineTime != "—"
            val alpineWindowTone = RiskPalette.tone(
                if (hasAlpineWindow) {
                    RiskAggregation.worstOf(stats.alpineRiskLevel, stats.descentRiskLevel)
                } else {
                    null
                },
                isDark
            )
            AlpineWindowPanel(
                startTime = stats.alpineStartTime,
                endTime = stats.alpineStartEndTime,
                deadlineTime = stats.alpineDeadlineTime,
                isConservative = stats.alpineConservative,
                isDescentUrgent = stats.descentUrgent,
                conservativeLevel = stats.alpineRiskLevel,
                urgentLevel = stats.descentRiskLevel,
                tint = alpineWindowTone.tint,
                bg = alpineWindowTone.container,
                border = BorderStroke(1.2.dp, alpineWindowTone.border),
                isDark = isDark
            )
        }
    }
}

@Composable
fun DailyMetricBadge(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    title: String,
    value: String,
    subtitle: String,
    tint: Color,
    statusBg: Color,
    statusBorder: BorderStroke
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        border = statusBorder,
        colors = CardDefaults.cardColors(
            containerColor = statusBg
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = title,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    color = getTextColor(0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Black,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 8.sp,
                lineHeight = 10.sp,
                color = getTextColor(0.6f),
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp)
            )
        }
    }
}

@Composable
fun SunlightWindowPanel(
    sunrise: String,
    sunset: String,
    daylightDuration: String,
    tint: Color,
    bg: Color,
    border: BorderStroke,
    iconTint: Color,
    isDark: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        border = border,
        colors = CardDefaults.cardColors(containerColor = bg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            // هدر: عنوان + برچسب بازه نور
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = WeatherMetricIcons.Sun,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "زمان‌بندی روشنایی روز",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = getTextColor(0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(100),
                    color = tint.copy(alpha = if (isDark) 0.10f else 0.07f),
                    border = BorderStroke(0.8.dp, tint.copy(alpha = 0.22f))
                ) {
                    Text(
                        text = "بازه صعود آفتاب",
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = tint,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // طلوع و غروب خورشید در دو کارت هم‌اندازه
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DailyTimeChip(
                    icon = Icons.Default.KeyboardArrowUp,
                    label = "طلوع خورشید",
                    value = sunrise,
                    tint = tint,
                    isDark = isDark,
                    modifier = Modifier.weight(1f)
                )
                DailyTimeChip(
                    icon = Icons.Default.KeyboardArrowDown,
                    label = "غروب خورشید",
                    value = sunset,
                    tint = tint,
                    isDark = isDark,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // مدت روشنایی روز
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = if (isDark) 0.06f else 0.04f))
                    .border(0.8.dp, tint.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = WeatherMetricIcons.Sun,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "مدت روشنایی روز",
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = getTextColor(0.5f),
                        maxLines = 1
                    )
                    Text(
                        text = daylightDuration,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Black,
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "صعود و فرود را داخل بازه نور کافی برنامه‌ریزی کنید؛ چراغ سر برای احتیاط همراه باشد.",
                fontSize = 8.5.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Medium,
                color = getTextColor(0.7f)
            )
        }
    }
}

@Composable
fun AlpineWindowPanel(
    startTime: String,
    endTime: String,
    deadlineTime: String,
    isConservative: Boolean,
    isDescentUrgent: Boolean,
    conservativeLevel: RiskLevel? = null,
    urgentLevel: RiskLevel? = null,
    tint: Color,
    bg: Color,
    border: BorderStroke,
    isDark: Boolean
) {
    val hasWindow = startTime != "—" && endTime != "—" && deadlineTime != "—"
    val hasStartRisk = conservativeLevel != null
    val badgeText = when {
        !hasWindow -> "داده نامشخص"
        !hasStartRisk -> "ریسک نامشخص"
        isConservative -> "شروع محافظه‌کارانه"
        else -> "شروع استاندارد"
    }
    val badgeColor = when {
        !hasWindow || !hasStartRisk -> RiskPalette.tint(null, isDark)
        isConservative -> RiskPalette.tint(conservativeLevel, isDark)
        else -> tint
    }
    val deadlineColor = when {
        !hasWindow || urgentLevel == null -> RiskPalette.tint(null, isDark)
        isDescentUrgent -> RiskPalette.tint(urgentLevel, isDark)
        else -> tint
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        border = border,
        colors = CardDefaults.cardColors(containerColor = bg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            // هدر: عنوان + وضعیت شروع
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.DirectionsRun,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "پنجره طلایی آلپاین",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = getTextColor(0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(100),
                    color = badgeColor.copy(alpha = if (isDark) 0.12f else 0.08f),
                    border = BorderStroke(0.8.dp, badgeColor.copy(alpha = 0.25f))
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // شروع و پایان بازه حرکت طلایی
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DailyTimeChip(
                    icon = Icons.Default.PlayArrow,
                    label = "شروع حرکت",
                    value = startTime,
                    tint = tint,
                    isDark = isDark,
                    modifier = Modifier.weight(1f)
                )
                DailyTimeChip(
                    icon = Icons.Default.Flag,
                    label = "پایان بازه شروع",
                    value = endTime,
                    tint = tint,
                    isDark = isDark,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // آخرین ضرب‌الاجل بازگشت
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(deadlineColor.copy(alpha = if (isDark) 0.08f else 0.05f))
                    .border(0.8.dp, deadlineColor.copy(alpha = 0.20f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Timer,
                    contentDescription = null,
                    tint = deadlineColor,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "آخرین ضرب‌الاجل بازگشت قله",
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = getTextColor(0.5f),
                        maxLines = 1
                    )
                    Text(
                        text = deadlineTime,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Black,
                        color = deadlineColor,
                        maxLines = 1
                    )
                    Text(
                        text = when {
                            !hasWindow -> "زمان‌بندی فرود نامشخص است"
                            urgentLevel == null -> "ارزیابی ریسک فرود کامل نیست"
                            isDescentUrgent -> "بازگشت الزامی قبل از ناپایداری ظهر"
                            else -> "بازه فرود ایمن پیش از تغییر جبهه"
                        },
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Medium,
                        color = getTextColor(0.62f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = when {
                    !hasWindow -> "اطلاعات زمان‌بندی پنجره آلپاین در دسترس نیست؛ برنامه حرکت را با احتیاط و بر اساس شرایط میدانی تنظیم کنید."
                    !hasStartRisk -> "داده ریسک ناپایداری جوی برای این روز کامل نیست؛ زمان‌بندی را با احتیاط و بر اساس شرایط میدانی تنظیم کنید."
                    isConservative -> "به دلیل ناپایداری جوی، شروع حرکت با تأخیر محافظه‌کارانه و بازگشت زودهنگام برنامه‌ریزی شود."
                    else -> "حرکت زودهنگام استاندارد؛ پیش از گرم شدن هوا و ناپایداری ظهرگاهی به کمپ بازگردید."
                },
                fontSize = 8.5.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Medium,
                color = getTextColor(0.7f)
            )
        }
    }
}

@Composable
fun MoonAtmospherePanel(
    moonName: String,
    moonEmoji: String,
    moonIllumination: String,
    moonAvailable: Boolean = false,
    moonrise: String,
    moonset: String,
    moonAltitudeText: String,
    effectiveIllumination: String,
    isMoonAboveHorizon: Boolean,
    advisory: String,
    tint: Color,
    bg: Color,
    border: BorderStroke,
    isDark: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        border = border,
        colors = CardDefaults.cardColors(containerColor = bg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            // هدر: عنوان + برچسب کاربرد
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = WeatherMetricIcons.Moon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "پایش اتمسفر شب و فاز ماه",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = getTextColor(0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(100),
                    color = tint.copy(alpha = if (isDark) 0.12f else 0.08f),
                    border = BorderStroke(0.8.dp, tint.copy(alpha = 0.25f))
                ) {
                    Text(
                        text = "ناوبری تاریکی صعود",
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = tint,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // فاز ماه و درصد روشنایی
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = moonEmoji,
                    fontSize = 26.sp,
                    lineHeight = 26.sp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "فاز ماه: ${if (moonAvailable) moonName else "نامشخص"}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (moonAvailable) {
                            "روشنایی قرص ماه: $moonIllumination٪"
                        } else {
                            "روشنایی قرص ماه: نامشخص"
                        },
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = getTextColor(0.62f),
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // طلوع و غروب ماه در دو کارت هم‌اندازه
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DailyTimeChip(
                    icon = Icons.Default.KeyboardArrowUp,
                    label = "طلوع ماه",
                    value = if (moonAvailable) moonrise else "نامشخص",
                    tint = tint,
                    isDark = isDark,
                    modifier = Modifier.weight(1f)
                )
                DailyTimeChip(
                    icon = Icons.Default.KeyboardArrowDown,
                    label = "غروب ماه",
                    value = if (moonAvailable) moonset else "نامشخص",
                    tint = tint,
                    isDark = isDark,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // وضعیت ماه در ساعت صعود شبانه (۲ بامداد)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = if (isDark) 0.08f else 0.05f))
                    .border(0.8.dp, tint.copy(alpha = 0.18f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = WeatherMetricIcons.Moon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            !moonAvailable -> "وضعیت ماه در ۲ بامداد نامشخص است"
                            isMoonAboveHorizon -> "ماه در ۲ بامداد بالای افق قله است"
                            else -> "ماه در ۲ بامداد زیر افق قله است"
                        },
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Black,
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = when {
                            !moonAvailable -> "داده ارتفاع و بازتاب ماه در دسترس نیست"
                            isMoonAboveHorizon ->
                                "زاویه ارتفاع: $moonAltitudeText° • بازتاب مؤثر: $effectiveIllumination٪"
                            else -> "تاریکی مطلق • بازتاب مؤثر: ۰٪"
                        },
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = getTextColor(0.62f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = advisory,
                fontSize = 8.5.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Medium,
                color = getTextColor(0.7f)
            )
        }
    }
}

@Composable
private fun DailyTimeChip(
    icon: ImageVector,
    label: String,
    value: String,
    tint: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (isDark) Color.White.copy(alpha = 0.03f) else Color.Black.copy(alpha = 0.025f))
            .border(0.8.dp, tint.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint.copy(alpha = 0.85f),
            modifier = Modifier.size(13.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                fontSize = 7.5.sp,
                fontWeight = FontWeight.Bold,
                color = getTextColor(0.5f),
                maxLines = 1
            )
            Text(
                text = value,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Black,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HourlyAlertBadge(
    icon: ImageVector,
    tint: Color,
    contentDescription: String
) {
    Box(
        modifier = Modifier
            .size(15.dp)
            .clip(RoundedCornerShape(100))
            .background(tint.copy(alpha = 0.14f))
            .border(0.6.dp, tint.copy(alpha = 0.30f), RoundedCornerShape(100)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(9.dp)
        )
    }
}

@Composable
private fun AltitudeMetricItem(
    icon: ImageVector? = null,
    prefix: String? = null,
    value: String,
    tint: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(10.dp)
            )
        }
        if (prefix != null) {
            Text(
                text = prefix,
                fontSize = 7.5.sp,
                fontWeight = FontWeight.Bold,
                color = getTextColor(0.52f),
                maxLines = 1
            )
        }
        Text(
            text = value,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Black,
            color = tint,
            maxLines = 1
        )
    }
}
