package com.riki.chordwave.ui.launch

import android.content.Context
import android.graphics.Shader
import android.os.Build
import android.os.Trace
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.riki.chordwave.constants.BlurQuality
import com.riki.chordwave.constants.BlurQualityKey
import com.riki.chordwave.constants.BlurStrengthPxKey
import com.riki.chordwave.constants.DisableBlurKey
import com.riki.chordwave.constants.ElementBlurKey
import com.riki.chordwave.constants.EnableElementBlurAnimatorKey
import com.riki.chordwave.constants.EnableProgressiveBlurKey
import com.riki.chordwave.constants.PreloadAnimationsKey
import com.riki.chordwave.ui.component.BlurEffectCache
import com.riki.chordwave.ui.component.CardCloseSpec
import com.riki.chordwave.ui.component.CardOpenSpec
import com.riki.chordwave.ui.component.DefaultBlurQuality
import com.riki.chordwave.ui.component.GlassChromeBlurRadius
import com.riki.chordwave.ui.component.glassDownscale
import com.riki.chordwave.ui.component.variableBlurShader
import com.riki.chordwave.ui.player.PlayerPageCloseSpring
import com.riki.chordwave.ui.player.PlayerPageOpenSpring
import com.riki.chordwave.ui.utils.MochyMotion
import com.riki.chordwave.ui.player.customize.sharedWarpShader
import com.riki.chordwave.ui.player.flagship.sharedAmbientShader
import com.riki.chordwave.ui.player.sharedBloomShader
import com.riki.chordwave.ui.player.sharedLegacyShader
import com.riki.chordwave.utils.dataStore
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber

private val prepared = AtomicBoolean()

// the first card normally pays for loading the spring solver and the rectangle converter
private fun prepareCardMotion() {
    val card = Rect(0f, 0f, 160f, 104f)
    val page = Rect(0f, 0f, 400f, 880f)
    TargetBasedAnimation(CardOpenSpec, Rect.VectorConverter, card, page).getValueFromNanos(16_000_000L)
    TargetBasedAnimation(CardCloseSpec, Rect.VectorConverter, page, card).getValueFromNanos(16_000_000L)
    TargetBasedAnimation(MochyMotion.NavSlide, IntOffset.VectorConverter, IntOffset(400, 0), IntOffset.Zero).getValueFromNanos(16_000_000L)
    TargetBasedAnimation(MochyMotion.PlayerSheetDp, Dp.VectorConverter, 64.dp, 880.dp).getValueFromNanos(16_000_000L)
    for (spec in listOf(MochyMotion.NavFade, MochyMotion.Morph, PlayerPageOpenSpring, PlayerPageCloseSpring)) {
        TargetBasedAnimation(spec, Float.VectorConverter, 0f, 1f).getValueFromNanos(16_000_000L)
    }
}

// only create the shared programs here, each draw still supplies its own shader uniforms
internal suspend fun preloadAnimations(context: Context) = withContext(Dispatchers.Default) {
    if (prepared.get()) return@withContext
    try {
        val prefs = context.dataStore.data.first()
        if (prefs[PreloadAnimationsKey] == false || prefs[EnableElementBlurAnimatorKey] == false) return@withContext
        if (!prepared.compareAndSet(false, true)) return@withContext
        Trace.beginSection("Mochy.preloadAnimations")
        try {
            prepareCardMotion()
            val glass = prefs[DisableBlurKey] != true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (glass) {
                    val low = (prefs[BlurQualityKey] ?: DefaultBlurQuality.name) == BlurQuality.LOW.name
                    val strength = (prefs[BlurStrengthPxKey] ?: 25f) / 25f
                    val chrome = BlurEffectCache.effectiveRadius(GlassChromeBlurRadius * strength)
                    BlurEffectCache.get(chrome / glassDownscale(chrome, low))
                    // warm the radii the smaller page layer actually uses on this phone
                    val peak = 16f * context.resources.displayMetrics.density * strength
                    val scaled = peak / glassDownscale(peak, low)
                    for (step in 1..16) BlurEffectCache.get(scaled * step / 16f)
                }
                if (prefs[ElementBlurKey] != false) {
                    for (step in 1..8) BlurEffectCache.get(step * 2f, Shader.TileMode.DECAL)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (glass && prefs[EnableProgressiveBlurKey] != false) variableBlurShader
                sharedWarpShader
                sharedAmbientShader
                sharedBloomShader
                sharedLegacyShader
            }
        } finally {
            Trace.endSection()
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Timber.w(failure, "ou shiiii, could not preload this things")
    }
}
