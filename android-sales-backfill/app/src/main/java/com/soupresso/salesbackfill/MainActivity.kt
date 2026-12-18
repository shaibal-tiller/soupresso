package com.soupresso.salesbackfill

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import java.time.LocalDate

val BrandGreen = Color(0xFF1F5C42)
val BrandGold = Color(0xFFC98A1F)
val BgWarm = Color(0xFFFBF6EC)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = BrandGreen,
                    secondary = BrandGold,
                    background = BgWarm,
                    surface = BgWarm,
                )
            ) { App() }
        }
    }
}

@Composable
fun App(vm: BackfillViewModel = viewModel()) {
    var openDate by rememberSaveable { mutableStateOf<String?>(null) }
    var managing by rememberSaveable { mutableStateOf(false) }
    val date = openDate?.let(LocalDate::parse)
    if (managing) {
        BackHandler { managing = false }
        ManageItemsScreen(vm, onBack = { managing = false })
    } else if (date == null) {
        CalendarScreen(vm, onOpenDate = { openDate = it.toString() }, onManageItems = { managing = true })
    } else {
        BackHandler { openDate = null }
        DayScreen(vm, date, onBack = { openDate = null }, onChangeDate = { openDate = it.toString() })
    }
}

const val MIME_JSON = "application/json"
const val MIME_XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

fun exportFileName(ext: String) = "soupresso-sales-backfill-${LocalDate.now()}.$ext"

fun shareExport(context: Context, bytes: ByteArray, ext: String, mime: String) {
    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    val f = File(dir, exportFileName(ext))
    f.writeBytes(bytes)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Share export"))
}

fun toast(context: Context, msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
