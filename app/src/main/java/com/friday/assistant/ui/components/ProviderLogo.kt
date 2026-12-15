package com.friday.assistant.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.friday.assistant.R
import com.friday.assistant.data.ApiProviderLogo
import com.friday.assistant.ui.theme.SpecularHighlightSubtle

@Composable
fun ProviderLogo(
    logo: ApiProviderLogo,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp
) {
    val drawable = when (logo) {
        ApiProviderLogo.NVIDIA -> R.drawable.ic_provider_nvidia
        ApiProviderLogo.OPENAI -> R.drawable.ic_provider_openai
        ApiProviderLogo.OPENROUTER -> R.drawable.ic_provider_openrouter
        ApiProviderLogo.GROQ -> R.drawable.ic_provider_groq
        ApiProviderLogo.GOOGLE_GEMINI -> R.drawable.ic_provider_gemini
        ApiProviderLogo.CUSTOM -> R.drawable.ic_provider_custom
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, SpecularHighlightSubtle, RoundedCornerShape(size * 0.28f)),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(drawable),
            contentDescription = null,
            modifier = Modifier.size(size * 0.64f)
        )
    }
}
