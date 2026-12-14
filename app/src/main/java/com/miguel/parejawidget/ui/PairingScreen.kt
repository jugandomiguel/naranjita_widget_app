package com.miguel.parejawidget.ui

import android.graphics.Bitmap
import android.graphics.Color as AColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.crypto.Crypto
import com.miguel.parejawidget.crypto.PairingCode

fun qrBitmap(text: String, size: Int = 720): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
        for (x in 0 until size) for (y in 0 until size) setPixel(x, y, if (m[x, y]) AColor.BLACK else AColor.WHITE)
    }
}

@Composable
fun QrCard(store: Store) {
    val text = store.qrText() ?: return
    val bmp = remember(text) { qrBitmap(text) }
    Image(bmp.asImageBitmap(), "QR de emparejamiento", Modifier.size(280.dp))
    Text("Este QR contiene la clave de cifrado: enséñaselo solo a tu pareja y no lo compartas por chat.",
        style = MaterialTheme.typography.bodySmall)
}

@Composable
fun PairingScreen(store: Store, onPaired: () -> Unit) {
    val ctx = LocalContext.current
    var showQr by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Naranjita 🍊", style = MaterialTheme.typography.headlineLarge)
        if (!showQr) {
            Text("Para empezar, uno de los dos crea la pareja y el otro escanea el QR.")
            Button(onClick = {
                store.pair(PairingCode.newCoupleId(), Crypto.newKey()); showQr = true
            }, Modifier.fillMaxWidth()) { Text("Crear pareja (mostrar QR)") }
            OutlinedButton(onClick = {
                val opts = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
                GmsBarcodeScanning.getClient(ctx, opts).startScan()
                    .addOnSuccessListener { code ->
                        val r = PairingCode.decode(code.rawValue)
                        if (r == null) error = "Ese QR no es de Naranjita" else { store.pair(r.first, r.second); onPaired() }
                    }
                    .addOnFailureListener { error = "No se pudo escanear: ${it.message}" }
            }, Modifier.fillMaxWidth()) { Text("Unirme (escanear QR)") }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            RestoreBackup(store, onPaired)
        } else {
            Text("Pídele a tu pareja que abra la app, toque «Unirme» y escanee este código.")
            QrCard(store)
            Button(onClick = onPaired, Modifier.fillMaxWidth()) { Text("Ya escaneó, continuar") }
        }
    }
}
