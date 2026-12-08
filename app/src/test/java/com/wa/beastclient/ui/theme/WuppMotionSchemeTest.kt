package com.wa.beastclient.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import org.junit.Assert.assertTrue
import org.junit.Test

class WuppMotionSchemeTest {

    @Test
    fun noSpecOvershoots() {
        val specs = mapOf(
            "fastSpatial" to WuppMotionScheme.fastSpatialSpec<Float>(),
            "defaultSpatial" to WuppMotionScheme.defaultSpatialSpec<Float>(),
            "slowSpatial" to WuppMotionScheme.slowSpatialSpec<Float>(),
            "fastEffects" to WuppMotionScheme.fastEffectsSpec<Float>(),
            "defaultEffects" to WuppMotionScheme.defaultEffectsSpec<Float>(),
            "slowEffects" to WuppMotionScheme.slowEffectsSpec<Float>()
        )
        specs.forEach { (name, spec) ->
            assertTrue("$name should be a spring", spec is SpringSpec<Float>)
            val damping = (spec as SpringSpec<Float>).dampingRatio
            assertTrue("$name bounces (dampingRatio $damping)", damping >= Spring.DampingRatioNoBouncy)
        }
    }
}
