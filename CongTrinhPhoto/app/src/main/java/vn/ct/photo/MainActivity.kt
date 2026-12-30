@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package vn.ct.photo

import android.content.*
import android.graphics.*
import android.location.*
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.*
import androidx.activity.compose.*
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import java.util.zip.*
import kotlin.math.*

val Blue = androidx.compose.ui.graphics.Color(0xFF2E6A8E)
val Sky = androidx.compose.ui.graphics.Color(0xFFBFDDF0)

/** WGS84 -> VN-2000 (7 tham số, QĐ 05/2007), chiếu TM múi 3 độ. Trả về X (Bắc), Y (Đông). */
fun vn2000(lat: Double, lon: Double, h: Double, ktt: Double): Pair<Double, Double> {
    val a = 6378137.0; val f = 1 / 298.257223563; val e2 = f * (2 - f)
    val p = Math.toRadians(lat); val l = Math.toRadians(lon)
    val n = a / sqrt(1 - e2 * sin(p).pow(2))
    val x = (n + h) * cos(p) * cos(l) + 191.90441429
    val y = (n + h) * cos(p) * sin(l) + 39.30318279
    val z = (n * (1 - e2) + h) * sin(p) + 111.45032835
    val sec = PI / 648000
    val rx = 0.00928836 * sec; val ry = -0.01975479 * sec; val rz = 0.00427372 * sec
    val s = 1 - 0.252906278e-6
    val X = s * (x - rz * y + ry * z); val Y = s * (rz * x + y - rx * z); val Z = s * (-ry * x + rx * y + z)
    val r = hypot(X, Y); var B = atan2(Z, r * (1 - e2))
    repeat(5) { B = atan2(Z + e2 * a / sqrt(1 - e2 * sin(B).pow(2)) * sin(B), r) }
    val ep = e2 / (1 - e2); val N = a / sqrt(1 - e2 * sin(B).pow(2))
    val T = tan(B).pow(2); val C = ep * cos(B).pow(2); val A = (atan2(Y, X) - Math.toRadians(ktt)) * cos(B)
    val M = a * ((1 - e2/4 - 3*e2*e2/64 - 5*e2.pow(3)/256) * B - (3*e2/8 + 3*e2*e2/32 + 45*e2.pow(3)/1024) * sin(2*B) +
        (15*e2*e2/256 + 45*e2.pow(3)/1024) * sin(4*B) - 35*e2.pow(3)/3072 * sin(6*B))
    val north = 0.9999 * (M + N * tan(B) * (A*A/2 + (5-T+9*C+4*C*C) * A.pow(4)/24 + (61-58*T+T*T+600*C-330*ep) * A.pow(6)/720))
    val east = 500000 + 0.9999 * N * (A + (1-T+C) * A.pow(3)/6 + (5-18*T+T*T+72*C-58*ep) * A.pow(5)/120)
    return north to east
}

fun load(f: File, max: Int): Bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { d, info, _ ->
    val big = maxOf(info.size.width, info.size.height)
    if (big > max) d.setTargetSize(info.size.width * max / big, info.size.height * max / big)
    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.isMutableRequired = true
}

class MainActivity : ComponentActivity() {
    private val root by lazy { File(filesDir, "projects").apply { mkdirs() } }
    private val prefs by lazy { getSharedPreferences("s", 0) }
    private var tick by mutableIntStateOf(0)
    private var project by mutableStateOf<File?>(null)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        project = b?.getString("p")?.let(::File)
        setContent { MaterialTheme(lightColorScheme(primary = Blue, secondaryContainer = Sky)) { App() } }
    }
    override fun onSaveInstanceState(b: Bundle) { super.onSaveInstanceState(b); b.putString("p", project?.path) }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    private fun photos(d: File) = tick.let { d.listFiles { f -> f.extension == "jpg" }?.sortedByDescending { it.lastModified() } ?: emptyList() }
    private fun nextFile(d: File): File {
        var i = 1
        while (File(d, "%s_%03d.jpg".format(d.name.take(20), i)).exists()) i++
        return File(d, "%s_%03d.jpg".format(d.name.take(20), i))
    }

    @Composable fun Bar(title: String, back: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) =
        TopAppBar(title = { Text(title, maxLines = 1) },
            navigationIcon = { back?.let { IconButton(it) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") } } },
            actions = actions, colors = TopAppBarDefaults.topAppBarColors(Blue,
                titleContentColor = androidx.compose.ui.graphics.Color.White,
                navigationIconContentColor = androidx.compose.ui.graphics.Color.White,
                actionIconContentColor = androidx.compose.ui.graphics.Color.White))

    @Composable fun Check(text: String, on: Boolean, set: (Boolean) -> Unit) =
        Row(verticalAlignment = Alignment.CenterVertically) { Switch(on, set); Spacer(Modifier.width(12.dp)); Text(text) }

    @Composable fun App() {
        var settings by remember { mutableStateOf(false) }
        val p = project
        when {
            settings -> Settings { settings = false }
            p == null -> Home { settings = true }
            else -> Detail(p) { settings = true }
        }
    }

    @Composable fun Home(openSettings: () -> Unit) {
        var q by remember { mutableStateOf("") }
        var edit by remember { mutableStateOf<File?>(null) } // root = tạo mới
        var del by remember { mutableStateOf<File?>(null) }
        val list = tick.let { root.listFiles()?.filter { it.isDirectory && it.name.contains(q, true) }?.sortedBy { it.name } ?: emptyList() }
        Scaffold(topBar = { Bar("Công Trình Photo") { IconButton(openSettings) { Icon(Icons.Default.Settings, "Cài đặt") } } },
            floatingActionButton = { ExtendedFloatingActionButton({ edit = root }, containerColor = Blue,
                contentColor = androidx.compose.ui.graphics.Color.White) { Icon(Icons.Default.Add, null); Text("Tạo CT") } }) { pad ->
            LazyColumn(Modifier.padding(pad).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), placeholder = { Text("Tìm công trình") }, singleLine = true) }
                items(list) { d ->
                    var menu by remember { mutableStateOf(false) }
                    val ps = photos(d)
                    Card({ project = d }, Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp)) {
                            Column(Modifier.weight(1f)) { Text(d.name); Text("${ps.size} ảnh, ${ps.sumOf { it.length() } / 1048576} MB") }
                            Box {
                                IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Menu") }
                                DropdownMenu(menu, { menu = false }) {
                                    DropdownMenuItem({ Text("Đổi tên công trình") }, { menu = false; edit = d })
                                    DropdownMenuItem({ Text("Xóa công trình") }, { menu = false; del = d })
                                }
                            }
                        }
                    }
                }
            }
        }
        edit?.let { d ->
            var name by remember(d) { mutableStateOf(if (d == root) "" else d.name) }
            AlertDialog({ edit = null }, title = { Text("Tên công trình") },
                text = { OutlinedTextField(name, { name = it.replace("/", "-") }) },
                confirmButton = { TextButton({
                    val t = File(root, name.trim())
                    if (name.isBlank() || t.exists()) toast("Tên trống hoặc đã tồn tại")
                    else { if (d == root) t.mkdir() else d.renameTo(t); edit = null; tick++ }
                }) { Text("Lưu") } })
        }
        del?.let { d -> AlertDialog({ del = null }, title = { Text("Xóa ${d.name}?") }, text = { Text("Toàn bộ ảnh sẽ mất, không thể hoàn tác.") },
            confirmButton = { TextButton({ d.deleteRecursively(); del = null; tick++ }) { Text("Xóa") } },
            dismissButton = { TextButton({ del = null }) { Text("Hủy") } }) }
    }

    @Composable fun Detail(dir: File, openSettings: () -> Unit) {
        var sel by remember { mutableStateOf(setOf<File>()) }
        var zip by remember { mutableStateOf(false) }
        val temp = remember { File(filesDir, "capture.jpg") }
        val camera = rememberLauncherForActivityResult(TakePicture()) { ok -> if (ok) stamp(temp, dir) }
        val shoot = { camera.launch(FileProvider.getUriForFile(this, "vn.ct.photo.files", temp)) }
        val perm = rememberLauncherForActivityResult(RequestMultiplePermissions()) { shoot() }
        val pick = rememberLauncherForActivityResult(PickMultipleVisualMedia(50)) { uris ->
            uris.forEach { u -> contentResolver.openInputStream(u)?.use { i -> nextFile(dir).outputStream().use { i.copyTo(it) } } }
            tick++
        }
        val back = { if (zip) zip = false else project = null }
        BackHandler { back() }
        val all = photos(dir)
        if (zip) { ZipScreen(dir, sel.ifEmpty { all.toSet() }.toList(), back); return }
        Scaffold(topBar = { Bar(dir.name, back) { IconButton(openSettings) { Icon(Icons.Default.Settings, "Cài đặt dấu") } } },
            bottomBar = { Column(Modifier.navigationBarsPadding().padding(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ perm.launch(arrayOf("android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_COARSE_LOCATION")) }, Modifier.weight(1f)) { Text("Chụp ảnh") }
                    FilledTonalButton({ pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }, Modifier.weight(1f)) { Text("Chọn từ thư viện") }
                }
                OutlinedButton({ zip = true }, Modifier.fillMaxWidth(), enabled = all.isNotEmpty()) {
                    Text(if (sel.isEmpty()) "Nén ZIP toàn bộ" else "Nén ZIP ${sel.size} ảnh đã chọn") }
            } }) { pad ->
            LazyVerticalGrid(GridCells.Fixed(3), Modifier.padding(pad), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(all, key = { it.path }) { f ->
                    val bmp = remember(f, f.lastModified()) { load(f, 300).asImageBitmap() }
                    Box(Modifier.aspectRatio(1f).clickable { sel = if (f in sel) sel - f else sel + f }) {
                        Image(bmp, f.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        if (f in sel) Icon(Icons.Default.Check, "Đã chọn", Modifier.align(Alignment.TopEnd).background(Sky))
                    }
                }
            }
        }
    }

    /** Lấy GPS rồi đóng dấu lên ảnh vừa chụp. */
    private fun stamp(src: File, dir: File) {
        fun save(loc: Location?) {
            val bmp = load(src, 3000); val lines = mutableListOf<String>()
            if (prefs.getBoolean("gps", true)) {
                if (loc == null) lines += "GPS: không có tín hiệu" else {
                    val k = prefs.getString("ktt", "108.25")!!.toDoubleOrNull() ?: 108.25
                    val (x, y) = vn2000(loc.latitude, loc.longitude, loc.altitude, k)
                    lines += "VN-2000 X=%.1f  Y=%.1f (KTT %.2f°)  ±%.0fm".format(Locale.US, x, y, k, loc.accuracy)
                }
            }
            if (prefs.getBoolean("time", true)) lines += SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date())
            prefs.getString("note", "")!!.takeIf { it.isNotBlank() }?.let { lines += it }
            val out = nextFile(dir)
            if (prefs.getBoolean("name", true)) lines += out.name
            val c = Canvas(bmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = bmp.width / 38f; color = Color.WHITE; setShadowLayer(6f, 2f, 2f, Color.BLACK) }
            val pos = prefs.getInt("pos", 0) // 0 dưới phải, 1 trên trái, 2 trên phải, 3 dưới trái
            lines.forEachIndexed { i, s ->
                val x = if (pos == 0 || pos == 2) bmp.width - paint.measureText(s) - 20 else 20f
                val y = if (pos == 1 || pos == 2) (i + 1.3f) * paint.textSize else bmp.height - (lines.size - i - 0.6f) * paint.textSize
                c.drawText(s, x, y, paint)
            }
            out.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            tick++; toast("Đã lưu ${out.name}")
        }
        if (!prefs.getBoolean("gps", true)) return save(null)
        val lm = getSystemService(LocationManager::class.java)
        try { toast("Đang lấy GPS…"); lm.getCurrentLocation(LocationManager.GPS_PROVIDER, null, mainExecutor) { save(it) } }
        catch (e: SecurityException) { save(null) }
    }

    @Composable fun Settings(back: () -> Unit) {
        BackHandler { back() }
        Scaffold(topBar = { Bar("Cài đặt máy ảnh", back) }) { pad ->
            Column(Modifier.padding(pad).padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("gps" to "Tọa độ GPS", "time" to "Ngày giờ", "name" to "Tự động thêm tên tệp").forEach { (k, label) ->
                    var v by remember { mutableStateOf(prefs.getBoolean(k, true)) }
                    Check(label, v) { v = it; prefs.edit().putBoolean(k, it).apply() }
                }
                listOf("note" to "Nội dung ghi chú (lý trình, cấu kiện…)", "ktt" to "Kinh tuyến trục (độ, vd 107.75)").forEach { (k, label) ->
                    var v by remember { mutableStateOf(prefs.getString(k, if (k == "ktt") "108.25" else "")!!) }
                    OutlinedTextField(v, { v = it; prefs.edit().putString(k, it).apply() }, Modifier.fillMaxWidth(), label = { Text(label) })
                }
                Text("Vị trí dấu")
                var pos by remember { mutableIntStateOf(prefs.getInt("pos", 0)) }
                listOf("Góc dưới bên phải", "Góc trên bên trái", "Góc trên bên phải", "Góc dưới bên trái").forEachIndexed { i, s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(pos == i, { pos = i; prefs.edit().putInt("pos", i).apply() }); Text(s) }
                }
            }
        }
    }

    @Composable fun ZipScreen(dir: File, files: List<File>, back: () -> Unit) {
        var name by remember { mutableStateOf("${dir.name}_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())}") }
        var quality by remember { mutableIntStateOf(0) }
        var share by remember { mutableStateOf(true) }
        Scaffold(topBar = { Bar("Nén & Chia sẻ", back) }) { pad ->
            Column(Modifier.padding(pad).padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${files.size} ảnh được chọn")
                OutlinedTextField(name, { name = it.replace("/", "-") }, Modifier.fillMaxWidth(), label = { Text("Tên file ZIP") })
                listOf("Gốc (Original)", "Cao (1080p)", "Trung bình (720p)").forEachIndexed { i, s ->
                    Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(quality == i, { quality = i }); Text(s) } }
                Check("Chia sẻ ngay", share) { share = it }
                Button({
                    val out = File(filesDir, "_Exports/$name.zip").apply { parentFile!!.mkdirs() }
                    ZipOutputStream(out.outputStream()).use { z -> files.forEach { f ->
                        z.putNextEntry(ZipEntry(f.name))
                        if (quality == 0) f.inputStream().use { it.copyTo(z) }
                        else load(f, if (quality == 1) 1920 else 1280).compress(Bitmap.CompressFormat.JPEG, 85, z)
                        z.closeEntry()
                    } }
                    toast("Đã nén: ${out.name}")
                    if (share) {
                        val u: Uri = FileProvider.getUriForFile(this@MainActivity, "vn.ct.photo.files", out)
                        val send = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        send.clipData = ClipData.newRawUri("", u)
                        startActivity(Intent.createChooser(send, "Chia sẻ"))
                    }
                    back()
                }, Modifier.fillMaxWidth()) { Text("Tiến hành nén") }
            }
        }
    }
}
