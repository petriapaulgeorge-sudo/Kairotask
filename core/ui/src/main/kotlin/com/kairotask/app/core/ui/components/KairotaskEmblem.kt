package com.kairotask.app.core.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.kairotask.app.core.ui.R
import com.kairotask.app.core.ui.theme.KairotaskColors

/**
 * Reuses the exact adaptive launcher icon vectors (`ic_launcher_background` + `ic_launcher_foreground`)
 * across Onboarding, AuthLockScreen, and ProPaywallScreen.
 */
@Composable
fun KairotaskEmblem(
    size: Dp = 76.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(size * 0.26f)
    Box(
        modifier = modifier
            .size(size)
            .shadow(10.dp, shape, ambientColor = KairotaskColors.ElectricIndigo, spotColor = KairotaskColors.ElectricIndigo)
            .clip(shape)
            .border(
                width = 1.5.dp,
                brush = Brush.linearGradient(
                    listOf(KairotaskColors.SoftIndigo.copy(alpha = 0.6f), KairotaskColors.KairosAmber.copy(alpha = 0.7f))
                ),
                shape = shape
            ),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_launcher_background),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Image(
            painter = painterResource(id = R.drawable.ic_launcher_foreground),
            contentDescription = "Kairotask Emblem",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Generates an offline QR code bitmap for encrypted `.ktask` P2P task & coordinate sharing.
 */
@Composable
fun OfflineQrCodeView(
    payload: String,
    sizeDp: Dp = 200.dp,
    modifier: Modifier = Modifier
) {
    val bitmap = remember(payload) {
        runCatching {
            val dimension = 512
            val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, dimension, dimension)
            val bmp = Bitmap.createBitmap(dimension, dimension, Bitmap.Config.ARGB_8888)
            for (x in 0 until dimension) {
                for (y in 0 until dimension) {
                    bmp.setPixel(x, y, if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
                }
            }
            bmp.asImageBitmap()
        }.getOrNull()
    }

    if (bitmap != null) {
        Box(
            modifier = modifier
                .size(sizeDp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = bitmap,
                contentDescription = "Encrypted Kairotask QR Code",
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
