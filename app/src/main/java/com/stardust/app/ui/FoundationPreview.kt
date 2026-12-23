package com.stardust.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.stardust.app.ui.components.StardustAddStarButton
import com.stardust.app.ui.components.StardustEmptyHint
import com.stardust.app.ui.components.StardustTopBar
import com.stardust.app.ui.components.stardustSkyBackground
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.stardustHairline

/**
 * S1a foundation preview: the real Deep Space visual base (gradient, two very
 * faint nebula washes, tiled 256px film grain, 56dp top bar, empty hint and a
 * bottom-centre add button) built only from Stardust design tokens.
 *
 * Since S2a the production entry point is the star map; this preview remains
 * as a visual reference and design-system smoke screen.
 *
 * Pass [nightVision] = true for the dark-red L3 palette. Night vision is a
 * preview-only toggle here; it must never become a default L0 page control.
 */
@Composable
fun FoundationPreview(
    modifier: Modifier = Modifier,
    nightVision: Boolean = false,
) {
    StardustTheme(nightVision = nightVision) {
        StardustFoundationScreen(modifier = modifier)
    }
}

@Composable
private fun StardustFoundationScreen(modifier: Modifier = Modifier) {
    val colors = StardustTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .stardustSkyBackground(colors),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            StardustTopBar(totalCount = 0)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .height(stardustHairline())
                    .background(colors.hairline)
            )
            StardustEmptyHint(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
        }

        StardustAddStarButton(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 18.dp),
            onClick = {},
        )
    }
}

@Preview(
    name = "Foundation - Deep Space",
    showBackground = true,
    backgroundColor = 0xFF070A10,
    widthDp = 360,
    heightDp = 760,
)
@Composable
private fun FoundationDeepSpacePreview() {
    FoundationPreview()
}

@Preview(
    name = "Foundation - Night Vision",
    showBackground = true,
    backgroundColor = 0xFF0A0404,
    widthDp = 360,
    heightDp = 760,
)
@Composable
private fun FoundationNightVisionPreview() {
    FoundationPreview(nightVision = true)
}
