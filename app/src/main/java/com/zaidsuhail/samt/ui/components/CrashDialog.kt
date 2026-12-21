package com.zaidsuhail.samt.ui.components

import com.zaidsuhail.samt.ui.theme.WithTextScale
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zaidsuhail.samt.ui.theme.Palette
import com.zaidsuhail.samt.ui.theme.Type

/** Test builds only: the error from the last crash, ready to copy and send to the developer. */
@Composable
fun CrashDialog(report: String, onClose: () -> Unit) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) { WithTextScale {
        Column(
            Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 600.dp)
                .background(Palette.Ink)
                .padding(16.dp),
        ) {
            Text("Samt closed unexpectedly", style = Type.title)
            Spacer(Modifier.height(4.dp))
            Text("This is a test build. Copy the report below and send it to the developer.", style = Type.bodySmall)
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .background(Palette.InkDeep)
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp),
            ) {
                Text(report, style = Type.caption.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp, color = Palette.Text2))
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LineButton("Close", onClose, Modifier.weight(1f))
                GoldButton(
                    if (copied) "Copied" else "Copy report",
                    {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Samt crash report", report))
                        copied = true
                    },
                    Modifier.weight(1.3f),
                )
            }
        }
    } }
}
