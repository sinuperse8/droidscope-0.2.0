package com.droidscope.app

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.StatFs
import android.content.pm.PackageManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku
import java.io.File
import java.util.Locale

private enum class Tab(val title: String) { HOME("Home"), CPU("CPU"), GPU("GPU"), MEMORY("Memory"), BATTERY("Battery") }
private enum class Look { AMOLED, DARK, LIGHT }
private data class Snapshot(
    val charge:Int, val charging:Boolean, val temp:String, val volts:String,
    val totalRam:Long, val freeRam:Long, val cores:Int, val abi:String, val freq:String,
    val diskTotal:Long, val diskFree:Long, val resolution:String, val hz:String, val gl:String, val thermal:String
)

class MainActivity : ComponentActivity() { companion object { const val SHIZUKU_REQUEST = 1001 }
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { DroidScope() } }
}

@Composable
private fun DroidScope() {
    var tab by remember { mutableStateOf(Tab.HOME) }
    var look by remember { mutableStateOf(Look.AMOLED) }
    var showSettings by remember { mutableStateOf(false) }
    var live by remember { mutableStateOf(true) }
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("droidscope_prefs", Context.MODE_PRIVATE) }
    var setupComplete by remember { mutableStateOf(prefs.getBoolean("setup_complete", false)) }
    var shizukuOptIn by remember { mutableStateOf(prefs.getBoolean("shizuku_enabled", false)) }
    var look by remember { mutableStateOf(runCatching { Look.valueOf(prefs.getString("theme", "AMOLED") ?: "AMOLED") }.getOrDefault(Look.AMOLED)) }
    var seconds by remember { mutableIntStateOf(prefs.getInt("refresh_seconds", 2)) }
    var shizukuGranted by remember { mutableStateOf(false) }
    var shizukuRunning by remember { mutableStateOf(false) }
    var diagnostic by remember { mutableStateOf("No diagnostics run yet.") }
    var diagnosticBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        while (true) {
            shizukuRunning = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
            shizukuGranted = shizukuRunning && runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)
            delay(1500)
        }
    }
    DisposableEffect(Unit) {
        val listener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == MainActivity.SHIZUKU_REQUEST) shizukuGranted = grantResult == PackageManager.PERMISSION_GRANTED
        }
        Shizuku.addRequestPermissionResultListener(listener)
        onDispose { Shizuku.removeRequestPermissionResultListener(listener) }
    }
    LaunchedEffect(look, seconds, setupComplete, shizukuOptIn) {
        prefs.edit().putString("theme", look.name).putInt("refresh_seconds", seconds)
            .putBoolean("setup_complete", setupComplete).putBoolean("shizuku_enabled", shizukuOptIn).apply()
    }
    val bg = when(look) { Look.AMOLED -> Color.Black; Look.DARK -> Color(0xFF101216); Look.LIGHT -> Color(0xFFF4F5F7) }
    val panel = when(look) { Look.AMOLED -> Color(0xFF111318); Look.DARK -> Color(0xFF1D2128); Look.LIGHT -> Color.White }
    val fg = if(look == Look.LIGHT) Color(0xFF17191D) else Color(0xFFF5F6F8)
    val muted = if(look == Look.LIGHT) Color(0xFF666C75) else Color(0xFFA6ADBA)
    MaterialTheme(colorScheme = if(look == Look.LIGHT) lightColorScheme(primary=Color(0xFF176BCE), background=bg, surface=panel) else darkColorScheme(primary=Color(0xFF80B3FF), background=bg, surface=panel)) {
        Surface(Modifier.fillMaxSize().safeDrawingPadding(), color=bg) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal=20.dp, vertical=15.dp), verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if(showSettings) "Settings" else "DroidScope", color=fg, fontSize=25.sp, fontWeight=FontWeight.Bold)
                        Text(if(showSettings) "Personalise your device monitor" else "Hardware overview", color=muted, fontSize=12.sp)
                    }
                    IconButton(onClick={ showSettings = !showSettings }) { Icon(if(showSettings) Icons.Default.ArrowBack else Icons.Default.Settings, contentDescription="Settings", tint=fg) }
                }
                if (!setupComplete) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        SetupContent(look, { look=it }, shizukuOptIn, { shizukuOptIn=it }, { setupComplete=true }, panel, fg, muted)
                    }
                } else if(showSettings) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        SettingsContent(look,{look=it},live,{live=it},seconds,{seconds=it},
                            shizukuOptIn,{shizukuOptIn=it},shizukuRunning,shizukuGranted,
                            { runCatching { if (Shizuku.pingBinder()) Shizuku.requestPermission(MainActivity.SHIZUKU_REQUEST) } },
                            diagnostic,diagnosticBusy,{
                                if (shizukuGranted && !diagnosticBusy) {
                                    diagnosticBusy=true
                                    scope.launch(Dispatchers.IO) {
                                        val result = runCatching {
                                            @Suppress("DEPRECATION")
                                            val process = Shizuku.newProcess(arrayOf("sh","-c","id; getprop ro.hardware; getprop ro.board.platform"), null, null)
                                            val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
                                            process.waitFor()
                                            output.ifBlank { "No output returned." }
                                        }.getOrElse { "Diagnostic failed: " + (it.message ?: "unknown error") }
                                        withContext(Dispatchers.Main) { diagnostic=result; diagnosticBusy=false }
                                    }
                                }
                            },panel,fg,muted)
                    }
                } else {
                    val snap by rememberSnapshot(live,seconds)
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        AnimatedContent(targetState=tab, transitionSpec={
                            (fadeIn() + slideInVertically { it / 14 }) togetherWith
                                (fadeOut() + slideOutVertically { -it / 14 })
                        }, label="tab-transition") { page ->
                            when(page) {
                                Tab.HOME -> HomeContent(snap,panel,fg,muted)
                                Tab.CPU -> CpuContent(snap,panel,fg,muted)
                                Tab.GPU -> GpuContent(snap,panel,fg,muted)
                                Tab.MEMORY -> MemoryContent(snap,panel,fg,muted)
                                Tab.BATTERY -> BatteryContent(snap,panel,fg,muted)
                            }
                        }
                    }
                    NavigationBar(windowInsets=WindowInsets(0,0,0,0),containerColor=panel) {
                        Tab.values().forEach { t ->
                            val icon = when(t) { Tab.HOME -> Icons.Default.Dashboard; Tab.CPU -> Icons.Default.Memory; Tab.GPU -> Icons.Default.GraphicEq; Tab.MEMORY -> Icons.Default.Storage; Tab.BATTERY -> Icons.Default.BatteryFull }
                            NavigationBarItem(selected=tab==t,onClick={tab=t},icon={Icon(icon,contentDescription=t.title)},label={Text(t.title,fontSize=10.sp)})
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberSnapshot(live:Boolean, seconds:Int): State<Snapshot> {
    val context= LocalContext.current
    return produceState(initialValue=readSnapshot(context), live, seconds) {
        while(true) { value=readSnapshot(context); delay(if(live) seconds*1000L else 30000L) }
    }
}

private fun readSnapshot(c:Context):Snapshot {
    val b=c.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level=b?.getIntExtra(BatteryManager.EXTRA_LEVEL,0) ?: 0
    val scale=b?.getIntExtra(BatteryManager.EXTRA_SCALE,100) ?: 100
    val pct=if(scale>0) level*100/scale else 0
    val t=b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,-1) ?: -1
    val v=b?.getIntExtra(BatteryManager.EXTRA_VOLTAGE,-1) ?: -1
    val status=b?.getIntExtra(BatteryManager.EXTRA_STATUS,-1) ?: -1
    val am=c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val mi=ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
    val fs=StatFs(c.filesDir.absolutePath)
    val wm=c.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    @Suppress("DEPRECATION") val display=wm.defaultDisplay
    val dm=android.util.DisplayMetrics()
    @Suppress("DEPRECATION") display.getRealMetrics(dm)
    val frequency=runCatching {
        val all=(0 until Runtime.getRuntime().availableProcessors()).mapNotNull { n ->
            File("/sys/devices/system/cpu/cpu$n/cpufreq/scaling_cur_freq").takeIf { it.canRead() }?.readText()?.trim()?.toLongOrNull()
        }
        if(all.isEmpty()) "Unavailable" else "${all.minOrNull()!!/1000}–${all.maxOrNull()!!/1000} MHz"
    }.getOrDefault("Unavailable")
    val thermal=if(Build.VERSION.SDK_INT>=29) {
        val pm=c.getSystemService(Context.POWER_SERVICE) as PowerManager
        when(pm.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "None"; PowerManager.THERMAL_STATUS_LIGHT -> "Light"
            PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"; PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
            PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"; PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
            else -> "Unknown"
        }
    } else "Unavailable"
    val gl=runCatching { am.deviceConfigurationInfo.glEsVersion ?: "Unavailable" }.getOrDefault("Unavailable")
    return Snapshot(pct,status==BatteryManager.BATTERY_STATUS_CHARGING || status==BatteryManager.BATTERY_STATUS_FULL,
        if(t>=0) String.format(Locale.US,"%.1f °C",t/10f) else "Unavailable",
        if(v>0) String.format(Locale.US,"%.2f V",v/1000f) else "Unavailable",
        mi.totalMem,mi.availMem,Runtime.getRuntime().availableProcessors(),Build.SUPPORTED_ABIS.firstOrNull() ?: "Unknown",frequency,
        fs.totalBytes,fs.availableBytes,"${dm.widthPixels} × ${dm.heightPixels}",String.format(Locale.US,"%.0f Hz",display.refreshRate),"OpenGL ES $gl",thermal)
}

private fun gb(n:Long)=String.format(Locale.US,"%.2f GB",n/1073741824.0)

@Composable private fun Page(content:@Composable ColumnScope.()->Unit) { Column(Modifier.fillMaxSize().padding(horizontal=16.dp),content=content) }
@Composable private fun Heading(text:String,muted:Color) { Text(text,color=muted,fontSize=12.sp,fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(top=10.dp,bottom=7.dp)) }
@Composable private fun Tile(title:String,value:String,detail:String,panel:Color,fg:Color,muted:Color) {
    Card(colors=CardDefaults.cardColors(containerColor=panel),shape=RoundedCornerShape(18.dp),modifier=Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title,color=muted,fontSize=12.sp)
            Text(value,color=fg,fontSize=22.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=5.dp))
            if(detail.isNotBlank()) Text(detail,color=muted,fontSize=11.sp,modifier=Modifier.padding(top=3.dp))
        }
    }
}
@Composable private fun HomeContent(d:Snapshot,p:Color,f:Color,m:Color)=Page {
    LazyColumn(verticalArrangement=Arrangement.spacedBy(9.dp)) {
        item { Heading("DEVICE OVERVIEW",m) }
        item { Tile("Battery","${d.charge}% ",if(d.charging) "Charging / full" else "On battery",p,f,m) }
        item { Tile("Processor","${d.cores} logical cores",d.abi,p,f,m) }
        item { Tile("Memory",gb(d.totalRam-d.freeRam)+" used","of "+gb(d.totalRam)+" total",p,f,m) }
        item { Tile("Display",d.resolution,d.hz,p,f,m) }
        item { Heading("SYSTEM",m) }
        item { Tile("Android","Android ${Build.VERSION.RELEASE}","API ${Build.VERSION.SDK_INT} · ${Build.MANUFACTURER} ${Build.MODEL}",p,f,m) }
        item { Tile("Thermal status",d.thermal,"System thermal state, not a temperature measurement",p,f,m) }
        item { Tile("Storage volume",gb(d.diskTotal-d.diskFree)+" used","Volume containing app data; not whole-device storage",p,f,m) }
    }
}
@Composable private fun CpuContent(d:Snapshot,p:Color,f:Color,m:Color)=Page {
    LazyColumn(verticalArrangement=Arrangement.spacedBy(9.dp)) {
        item { Heading("PROCESSOR",m) }
        item { Tile("Logical cores",d.cores.toString(),"Android available processor count",p,f,m) }
        item { Tile("Architecture",d.abi,Build.SUPPORTED_ABIS.joinToString(),p,f,m) }
        item { Tile("Readable frequency range",d.freq,"Some devices restrict access to CPU frequency files",p,f,m) }
        item { Tile("CPU utilisation","Unavailable","A reliable system-wide figure is not exposed to ordinary apps",p,f,m) }
    }
}
@Composable private fun GpuContent(d:Snapshot,p:Color,f:Color,m:Color)=Page {
    LazyColumn(verticalArrangement=Arrangement.spacedBy(9.dp)) {
        item { Heading("GRAPHICS",m) }
        item { Tile("Graphics API",d.gl,"OpenGL ES capability reported by Android",p,f,m) }
        item { Tile("GPU model","Not exposed","Requires vendor-specific device access",p,f,m) }
        item { Tile("GPU utilisation","Unavailable","Not exposed through standard Android APIs",p,f,m) }
    }
}
@Composable private fun MemoryContent(d:Snapshot,p:Color,f:Color,m:Color)=Page {
    LazyColumn(verticalArrangement=Arrangement.spacedBy(9.dp)) {
        item { Heading("SYSTEM MEMORY",m) }
        item { Tile("Total RAM",gb(d.totalRam),"Physical memory reported by Android",p,f,m) }
        item { Tile("Available RAM",gb(d.freeRam),"ActivityManager estimate",p,f,m) }
        item { Tile("Used RAM (estimate)",gb((d.totalRam-d.freeRam).coerceAtLeast(0)),"Total minus available",p,f,m) }
        item { Heading("APP DATA VOLUME",m) }
        item { Tile("Total",gb(d.diskTotal),"Volume containing DroidScope app data",p,f,m) }
        item { Tile("Available",gb(d.diskFree),"Not whole-device free storage",p,f,m) }
    }
}
@Composable private fun BatteryContent(d:Snapshot,p:Color,f:Color,m:Color)=Page {
    LazyColumn(verticalArrangement=Arrangement.spacedBy(9.dp)) {
        item { Heading("BATTERY",m) }
        item { Tile("Charge","${d.charge}%",if(d.charging) "Charging or full" else "Not charging",p,f,m) }
        item { Tile("Temperature",d.temp,"Battery sensor reading",p,f,m) }
        item { Tile("Voltage",d.volts,"Battery voltage",p,f,m) }
        item { Tile("Health / cycle count","Not exposed","Not reliably available to ordinary apps",p,f,m) }
    }
}
@Composable private fun SetupContent(look:Look,setLook:(Look)->Unit,shizuku:Boolean,setShizuku:(Boolean)->Unit,finish:()->Unit,p:Color,f:Color,m:Color) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal=18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item { Spacer(Modifier.height(18.dp)) }
        item { Text("Welcome to DroidScope",color=f,fontSize=27.sp,fontWeight=FontWeight.Bold) }
        item { Text("Set up your hardware dashboard. You can change these choices later.",color=m,fontSize=14.sp) }
        item { Heading("CHOOSE YOUR THEME",m) }
        item {
            Card(colors=CardDefaults.cardColors(containerColor=p),shape=RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Look.values().forEach { option ->
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            RadioButton(selected=look==option,onClick={setLook(option)})
                            Text(when(option) { Look.AMOLED -> "AMOLED black"; Look.DARK -> "Dark grey"; Look.LIGHT -> "Light" },color=f)
                        }
                    }
                }
            }
        }
        item { Heading("OPTIONAL EXTRA ACCESS",m) }
        item {
            Card(colors=CardDefaults.cardColors(containerColor=p),shape=RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Shizuku support",color=f,fontWeight=FontWeight.SemiBold)
                    Text("Enables supported advanced diagnostics after Shizuku is installed, started and permission is granted. DroidScope works without it.",color=m,fontSize=12.sp)
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("Enable Shizuku features",color=f,modifier=Modifier.weight(1f))
                        Switch(checked=shizuku,onCheckedChange=setShizuku)
                    }
                }
            }
        }
        item { Button(onClick=finish,modifier=Modifier.fillMaxWidth()) { Text("Finish setup") } }
        item { Text("No root required for normal monitoring.",color=m,fontSize=11.sp) }
    }
}

@Composable private fun SettingsContent(look:Look,setLook:(Look)->Unit,live:Boolean,setLive:(Boolean)->Unit,seconds:Int,setSeconds:(Int)->Unit,shizukuOptIn:Boolean,setShizukuOptIn:(Boolean)->Unit,shizukuRunning:Boolean,shizukuGranted:Boolean,requestShizuku:()->Unit,diagnostic:String,diagnosticBusy:Boolean,runDiagnostic:()->Unit,p:Color,f:Color,m:Color) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        item { Heading("APPEARANCE",m) }
        item {
            Card(colors=CardDefaults.cardColors(containerColor=p),shape=RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text("Theme",color=f,fontWeight=FontWeight.SemiBold)
                    Look.values().forEach { option ->
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            RadioButton(selected=look==option,onClick={setLook(option)})
                            Text(when(option) { Look.AMOLED -> "AMOLED black (default)"; Look.DARK -> "Dark grey"; Look.LIGHT -> "Light" },color=f)
                        }
                    }
                }
            }
        }
        item { Heading("MONITORING",m) }
        item {
            Card(colors=CardDefaults.cardColors(containerColor=p),shape=RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text("Live refresh",color=f); Text("Update readings while open",color=m,fontSize=11.sp) }
                        Switch(checked=live,onCheckedChange=setLive)
                    }
                    Text("Refresh interval",color=f,fontWeight=FontWeight.SemiBold)
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        listOf(1,2,5).forEach { n -> FilterChip(selected=seconds==n,onClick={setSeconds(n)},label={Text("${n}s")}) }
                    }
                }
            }
        }
        item { Heading("SHIZUKU",m) }
        item {
            Card(colors=CardDefaults.cardColors(containerColor=p),shape=RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("Optional advanced access",color=f,fontWeight=FontWeight.SemiBold)
                    Text(if(!shizukuOptIn) "Shizuku support is disabled in setup." else if(!shizukuRunning) "Shizuku is not running. Install and start the Shizuku app first." else if(shizukuGranted) "Connected · permission granted" else "Shizuku is running · permission needed",color=if(shizukuGranted) Color(0xFF55D6A0) else m,fontSize=12.sp)
                    if(shizukuOptIn) {
                        Button(onClick=requestShizuku,enabled=shizukuRunning && !shizukuGranted,modifier=Modifier.fillMaxWidth()) { Text(if(shizukuGranted) "Permission granted" else "Grant Shizuku permission") }
                        OutlinedButton(onClick=runDiagnostic,enabled=shizukuGranted && !diagnosticBusy,modifier=Modifier.fillMaxWidth()) { Text(if(diagnosticBusy) "Running diagnostics…" else "Run read-only diagnostics") }
                        Text(diagnostic,color=m,fontSize=11.sp)
                        Text("Access depends on whether Shizuku runs as ADB shell or root and on device restrictions.",color=m,fontSize=10.sp)
                    }
                }
            }
        }
        item { Heading("ABOUT",m) }
        item { Tile("DroidScope","Version 0.3.0","Android device information · Experimental build",p,f,m) }
    }
}
