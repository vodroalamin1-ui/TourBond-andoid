package com.example.ui.components

import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.DeepEmerald
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.IvoryBackground
import com.example.ui.theme.MintAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan2

private val BrandGoldStart = Color(0xFFD97706)
private val BrandGoldMid = Color(0xFFF59E0B)
private val BrandGoldBright = Color(0xFFFDE047)

/**
 * Transparent-background TourBond TB Monogram icon mark.
 */
@Composable
fun TBMonogramMark(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    onDarkBackground: Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f,
    contentDescription: String? = "TourBond TB Monogram",
) {
    val drawableRes = if (onDarkBackground) {
        R.drawable.ic_tourbond_monogram_light
    } else {
        R.drawable.ic_tourbond_monogram
    }
    Image(
        painter = painterResource(id = drawableRes),
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size),
    )
}

/**
 * Horizontal TourBond brand logo with transparent background:
 * TB Monogram + divider + two-tone "TourBond" wordmark + optional "Plan • Travel • Share • Settle" tagline.
 */
@Composable
fun TourBondBrandLogo(
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    showTagline: Boolean = true,
    onDarkBackground: Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f,
) {
    val tourColor = if (onDarkBackground) IvoryBackground else DeepEmerald
    val bondColor = if (onDarkBackground) MintAccent else EmeraldPrimary
    val dividerColor = if (onDarkBackground) {
        IvoryBackground.copy(alpha = 0.28f)
    } else {
        DeepEmerald.copy(alpha = 0.24f)
    }
    val taglineColor = if (onDarkBackground) {
        IvoryBackground.copy(alpha = 0.88f)
    } else {
        DeepEmerald.copy(alpha = 0.82f)
    }

    val iconSize = if (compact) 40.dp else 54.dp
    val dividerHeight = if (compact) 30.dp else 42.dp
    val wordmarkSize = if (compact) 21.sp else 28.sp

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp),
    ) {
        TBMonogramMark(
            size = iconSize,
            onDarkBackground = onDarkBackground,
            contentDescription = "TourBond Logo",
        )

        Box(
            modifier = Modifier
                .width(1.2.dp)
                .height(dividerHeight)
                .background(dividerColor),
        )

        Column(verticalArrangement = Arrangement.Center) {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = tourColor, fontWeight = FontWeight.ExtraBold)) {
                        append("Tour")
                    }
                    withStyle(SpanStyle(color = bondColor, fontWeight = FontWeight.ExtraBold)) {
                        append("Bond")
                    }
                },
                fontSize = wordmarkSize,
                letterSpacing = (-0.5).sp,
                lineHeight = wordmarkSize,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showTagline) {
                Spacer(modifier = Modifier.height(if (compact) 1.dp else 3.dp))
                TourBondTaglineRow(
                    textColor = taglineColor,
                    compact = compact,
                )
            }
        }
    }
}

@Composable
fun TourBondTaglineRow(
    textColor: Color,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val dotColor = BrandGoldMid
    val lineColor = textColor.copy(alpha = 0.45f)
    val fontSize = if (compact) 9.5.sp else 12.sp
    val lineWidth = if (compact) 8.dp else 18.dp

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
    ) {
        Box(
            modifier = Modifier
                .width(lineWidth)
                .height(1.dp)
                .background(lineColor),
        )
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = textColor, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Medium)) {
                    append("Plan ")
                }
                withStyle(SpanStyle(color = dotColor, fontWeight = FontWeight.Bold)) {
                    append("•")
                }
                withStyle(SpanStyle(color = textColor, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Medium)) {
                    append(" Travel ")
                }
                withStyle(SpanStyle(color = dotColor, fontWeight = FontWeight.Bold)) {
                    append("•")
                }
                withStyle(SpanStyle(color = textColor, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Medium)) {
                    append(" Share ")
                }
                withStyle(SpanStyle(color = dotColor, fontWeight = FontWeight.Bold)) {
                    append("•")
                }
                withStyle(SpanStyle(color = textColor, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Medium)) {
                    append(" Settle")
                }
            },
            fontSize = fontSize,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(
            modifier = Modifier
                .width(lineWidth)
                .height(1.dp)
                .background(lineColor),
        )
    }
}

/**
 * Branded TourBond Splash Screen with staged 6-step animation (~2.0s total):
 * 1. Smooth Emerald-to-Ivory scenic horizon reveal (bridging seamlessly from Android 12+ Deep Emerald)
 * 2. Golden travel-route line drawing across the screen with soaring airplane
 * 3. TB Monogram fade + scale into view
 * 4. "TourBond" wordmark smooth reveal
 * 5. "Plan • Travel • Share • Settle" tagline fade-in
 * 6. Smooth transition into app content
 *
 * Respects system animation settings (`ANIMATOR_DURATION_SCALE` / `areAnimatorsEnabled`).
 */
@Composable
fun TourBondAnimatedSplashOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val animationsEnabled = remember(context) { areSystemAnimationsEnabled(context) }

    val scenicAlpha = remember { Animatable(if (animationsEnabled) 0f else 1f) }
    val routeProgress = remember { Animatable(if (animationsEnabled) 0f else 1f) }
    val monogramProgress = remember { Animatable(if (animationsEnabled) 0f else 1f) }
    val wordmarkProgress = remember { Animatable(if (animationsEnabled) 0f else 1f) }
    val taglineAlpha = remember { Animatable(if (animationsEnabled) 0f else 1f) }

    LaunchedEffect(animationsEnabled) {
        if (!animationsEnabled) {
            delay(320L)
            onFinished()
            return@LaunchedEffect
        }

        // Step 1: Emerald -> Ivory scenic backdrop fades in cleanly (0ms - 340ms)
        launch {
            scenicAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
            )
        }
        // Step 2: Golden travel-route line draws across the screen (140ms - 820ms)
        launch {
            delay(140L)
            routeProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 680, easing = FastOutSlowInEasing),
            )
        }
        // Step 3: TB Monogram fades and scales into view (440ms - 920ms)
        launch {
            delay(440L)
            monogramProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
            )
        }
        // Step 4: TourBond wordmark reveals smoothly (760ms - 1180ms)
        launch {
            delay(760L)
            wordmarkProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
            )
        }
        // Step 5: Tagline fades in (1040ms - 1380ms)
        launch {
            delay(1040L)
            taglineAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 340, easing = LinearOutSlowInEasing),
            )
        }

        // Step 6: Hold finished brand moment briefly, then fade smoothly into app (~1.72s + 300ms exit)
        delay(1720L)
        onFinished()
    }

    val routePath = remember { Path() }
    val segmentPath = remember { Path() }
    val pathMeasure = remember { PathMeasure() }
    val scaledPlanePath = remember { Path() }
    val scaleMatrix = remember { androidx.compose.ui.graphics.Matrix() }
    val planePath = remember {
        Path().apply {
            moveTo(11f, 0f)
            lineTo(-4f, -4.5f)
            lineTo(-1.5f, -0.8f)
            lineTo(-8.5f, -3.5f)
            lineTo(-9.5f, -2.2f)
            lineTo(-5.5f, 0f)
            lineTo(-9.5f, 2.2f)
            lineTo(-8.5f, 3.5f)
            lineTo(-1.5f, 0.8f)
            lineTo(-4f, 4.5f)
            close()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DeepEmerald)
            .testTag("tourbond_splash_overlay"),
    ) {
        // Scenic Emerald & Ivory atmospheric backdrop matching the Splash Screen reference
        Box(
            modifier = Modifier
                .fillMaxSize()
                .alpha(scenicAlpha.value),
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_tourbond_splash_scenery_1796536096638),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // Soft Ivory luminous veil on upper half so the centered brand lockup stays crisp
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to IvoryBackground.copy(alpha = 0.82f),
                            0.42f to IvoryBackground.copy(alpha = 0.35f),
                            0.75f to Color.Transparent,
                            1.0f to DeepEmerald.copy(alpha = 0.16f),
                        ),
                    ),
            )
        }

        // Golden travel-route path sweeping gracefully across the hero sky zone
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .alpha(scenicAlpha.value),
        ) {
            val progress = routeProgress.value
            if (progress > 0.005f) {
                val startX = -size.width * 0.06f
                val startY = size.height * 0.44f
                val ctrl1X = size.width * 0.28f
                val ctrl1Y = size.height * 0.41f
                val ctrl2X = size.width * 0.62f
                val ctrl2Y = size.height * 0.25f
                val endX = size.width * 1.06f
                val endY = size.height * 0.16f

                routePath.reset()
                routePath.moveTo(startX, startY)
                routePath.cubicTo(ctrl1X, ctrl1Y, ctrl2X, ctrl2Y, endX, endY)

                pathMeasure.setPath(routePath, false)
                val totalLength = pathMeasure.length
                if (totalLength > 0f) {
                    segmentPath.reset()
                    pathMeasure.getSegment(0f, totalLength * progress, segmentPath, true)

                    // Soft golden trail glow
                    drawPath(
                        path = segmentPath,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                BrandGoldStart.copy(alpha = 0.08f),
                                BrandGoldMid.copy(alpha = 0.28f),
                                BrandGoldBright.copy(alpha = 0.18f),
                            ),
                            start = Offset(startX, startY),
                            end = Offset(endX, endY),
                        ),
                        style = Stroke(
                            width = 9.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )

                    // Crisp main gold travel-route line (fades subtly to a whisper once complete)
                    val routeCoreAlpha = if (progress < 0.85f) 0.92f else 0.92f - ((progress - 0.85f) / 0.15f) * 0.48f
                    drawPath(
                        path = segmentPath,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                BrandGoldStart.copy(alpha = routeCoreAlpha),
                                BrandGoldMid.copy(alpha = routeCoreAlpha),
                                BrandGoldBright.copy(alpha = routeCoreAlpha),
                            ),
                            start = Offset(startX, startY),
                            end = Offset(endX, endY),
                        ),
                        style = Stroke(
                            width = 2.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )

                    // Gliding airplane at the tip of the drawing golden route
                    if (progress < 0.98f) {
                        val tipPos = pathMeasure.getPosition(totalLength * progress)
                        val tipTan = pathMeasure.getTangent(totalLength * progress)
                        val angleDeg = (atan2(tipTan.y, tipTan.x) * 180f / PI.toFloat())
                        val planeScale = density * 1.15f
                        scaledPlanePath.reset()
                        scaledPlanePath.addPath(planePath)
                        scaleMatrix.reset()
                        scaleMatrix.scale(planeScale, planeScale)
                        scaledPlanePath.transform(scaleMatrix)

                        translate(left = tipPos.x, top = tipPos.y) {
                            rotate(degrees = angleDeg, pivot = Offset.Zero) {
                                drawPath(
                                    path = scaledPlanePath,
                                    color = DeepEmerald.copy(alpha = (1f - (progress - 0.8f).coerceAtLeast(0f) * 5f).coerceIn(0f, 1f)),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Centered Hero Branding Stack (upper-center above the scenic hills)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(top = 74.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Step 3: TB Monogram fades and scales into view
                val monoAlpha = monogramProgress.value.coerceIn(0f, 1f)
                val monoScale = 0.78f + 0.22f * monogramProgress.value
                TBMonogramMark(
                    size = 122.dp,
                    onDarkBackground = false,
                    contentDescription = "TourBond Logo",
                    modifier = Modifier.graphicsLayer {
                        alpha = monoAlpha
                        scaleX = monoScale
                        scaleY = monoScale
                    },
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Step 4: Two-tone "TourBond" wordmark smooth reveal
                val wordAlpha = wordmarkProgress.value.coerceIn(0f, 1f)
                val wordOffsetY = (1f - wordmarkProgress.value) * 16f
                Box(
                    modifier = Modifier
                        .clipToBounds()
                        .graphicsLayer {
                            alpha = wordAlpha
                            translationY = wordOffsetY
                        },
                ) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = DeepEmerald, fontWeight = FontWeight.ExtraBold)) {
                                append("Tour")
                            }
                            withStyle(SpanStyle(color = EmeraldPrimary, fontWeight = FontWeight.ExtraBold)) {
                                append("Bond")
                            }
                        },
                        fontSize = 38.sp,
                        letterSpacing = (-0.8).sp,
                        lineHeight = 42.sp,
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Step 5: Tagline "Plan • Travel • Share • Settle" fades in
                TourBondTaglineRow(
                    textColor = DeepEmerald.copy(alpha = 0.88f),
                    compact = false,
                    modifier = Modifier.alpha(taglineAlpha.value.coerceIn(0f, 1f)),
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = stringResource(id = R.string.branding_watermark),
                    style = MaterialTheme.typography.labelSmall,
                    color = DeepEmerald.copy(alpha = 0.62f),
                    letterSpacing = 0.6.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .alpha(taglineAlpha.value.coerceIn(0f, 1f))
                        .testTag("splash_watermark_text"),
                )
            }
        }
    }
}

private fun areSystemAnimationsEnabled(context: Context): Boolean {
    val animatorScale = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
    }.getOrDefault(1f)
    val animatorsActive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        ValueAnimator.areAnimatorsEnabled()
    } else {
        true
    }
    return animatorScale > 0f && animatorsActive
}
