package com.amnpardaz.firewall.features.splash_screen.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import com.amnpardaz.firewall.features.managing_device_apps.presentation.app_list.AppListViewModel
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun SplashScreenPresentation(
    onSplashFinished: (() -> Unit)? = null,
    viewModel: AppListViewModel = hiltViewModel()
) {

    LaunchedEffect(Unit) {
        viewModel.refreshAllAppList()
    }

    val composition by rememberLottieComposition(
        LottieCompositionSpec.Asset("images/splash_transparent_background.json")
    )

    val progress by animateLottieCompositionAsState(
        composition = composition,
        iterations = 1,
        isPlaying = true
    )

    LaunchedEffect(Unit) {
        delay(4000.milliseconds)
        onSplashFinished?.invoke()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        LottieAnimation(
            contentScale = ContentScale.Crop,
            composition = composition,
            progress = { progress },
            modifier = Modifier.size(300.dp)
        )
    }
}
