package com.congtrinh.photo

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.rememberAsyncImagePainter
import com.google.android.gms.location.LocationServices
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF1E5B7E),
                    secondary = Color(0xFF2D7CA8)
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    CongTrinhApp()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CongTrinhApp() {
    val context = LocalContext.current
    val rootDir = remember { File(context.getExternalFilesDir(null), "CongTrinhPhoto").apply { mkdirs() } }
    val exportDir = remember { File(rootDir, "_Exports").apply { mkdirs() } }

    var projects by remember { mutableStateOf(listProjects(rootDir)) }
    var selectedPath by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedProject = selectedPath?.let { File(it) }?.takeIf { it.isDirectory }
    val prefs = remember { context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf<File?>(null) }
    var showDeleteDialog by remember { mutableStateOf<File?>(null) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    // Cài đặt chụp & tọa độ
    var coordMode by remember { mutableStateOf(prefs.getString("mode", null) ?: "VN2000") } // VN2000, WGS84, BOTH
    var kttDeg by remember { mutableStateOf(prefs.getString("ktt", null)?.toDoubleOrNull() ?: 108.25) } // 108°15'
    var muiChieu by remember { mutableStateOf(3) }
    var customNote by remember { mutableStateOf(prefs.getString("note", null) ?: "") }

    fun refreshProjects() {
        projects = listProjects(rootDir)
    }

    if (selectedProject == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("CongTrinh Photo", color = Color.White, fontWeight = FontWeight.Bold) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF1E5B7E)),
                    actions = {
                        IconButton(onClick = { showSettingsDialog = true }) {
                            Icon(Icons.Default.Settings, contentDescription = "Cài đặt", tint = Color.White)
                        }
                    }
                )
            },
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = { showCreateDialog = true },
                    icon = { Icon(Icons.Default.Add, null) },
                    text = { Text("Tạo CT") },
                    containerColor = Color(0xFF1E5B7E),
                    contentColor = Color.White
                )
            }
        ) { pad ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(pad).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(projects) { dir ->
                    val count = dir.listFiles()?.count { it.extension.lowercase() in listOf("jpg", "jpeg", "png") } ?: 0
                    var menuExpanded by remember { mutableStateOf(false) }

                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { selectedPath = dir.absolutePath },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFEAF3F8))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dir.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                Text("$count ảnh", color = Color.DarkGray, style = MaterialTheme.typography.bodySmall)
                            }
                            Box {
                                IconButton(onClick = { menuExpanded = true }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "Menu")
                                }
                                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Đổi tên công trình") },
                                        leadingIcon = { Icon(Icons.Default.Edit, null) },
                                        onClick = {
                                            menuExpanded = false
                                            showRenameDialog = dir
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Nén ZIP toàn bộ") },
                                        leadingIcon = { Icon(Icons.Default.Archive, null) },
                                        onClick = {
                                            menuExpanded = false
                                            val imgs = dir.listFiles()?.filter { it.extension.lowercase() in listOf("jpg", "jpeg", "png") } ?: emptyList()
                                            if (imgs.isEmpty()) {
                                                Toast.makeText(context, "Chưa có ảnh để nén", Toast.LENGTH_SHORT).show()
                                            } else {
                                                val zipFile = File(exportDir, "${dir.name}_${timeStamp()}.zip")
                                                ZipExportHelper.zipFiles(imgs, zipFile)
                                                shareFile(context, zipFile, "application/zip")
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Xóa công trình", color = Color.Red) },
                                        leadingIcon = { Icon(Icons.Default.Delete, null, tint = Color.Red) },
                                        onClick = {
                                            menuExpanded = false
                                            showDeleteDialog = dir
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        ProjectDetailScreen(
            projectDir = selectedProject,
            allProjects = projects.filter { it.absolutePath != selectedProject.absolutePath },
            exportDir = exportDir,
            coordMode = coordMode,
            kttDeg = kttDeg,
            muiChieu = muiChieu,
            customNote = customNote,
            onBack = {
                selectedPath = null
                refreshProjects()
            },
            onOpenSettings = { showSettingsDialog = true }
        )
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Tạo công trình mới") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Mã / Tên công trình") }, singleLine = true)
            },
            confirmButton = {
                Button(onClick = {
                    val safe = name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
                    if (safe.isNotEmpty()) {
                        File(rootDir, safe).mkdirs()
                        refreshProjects()
                    }
                    showCreateDialog = false
                }) { Text("Tạo") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Hủy") } }
        )
    }

    showRenameDialog?.let { target ->
        var newName by remember { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = null },
            title = { Text("Đổi tên công trình") },
            text = {
                OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("Tên mới") }, singleLine = true)
            },
            confirmButton = {
                Button(onClick = {
                    val safe = newName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
                    if (safe.isNotEmpty()) {
                        target.renameTo(File(rootDir, safe))
                        refreshProjects()
                    }
                    showRenameDialog = null
                }) { Text("Lưu") }
            },
            dismissButton = { TextButton(onClick = { showRenameDialog = null }) { Text("Hủy") } }
        )
    }

    showDeleteDialog?.let { target ->
        AlertDialog(
            onDismissRequest = { showDeleteDialog = null },
            title = { Text("Xóa công trình: ${target.name}?") },
            text = { Text("Chọn 'Xóa vĩnh viễn' để xóa luôn thư mục và toàn bộ ảnh trên máy. Hành động này không thể hoàn tác.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Red),
                    onClick = {
                        target.deleteRecursively()
                        refreshProjects()
                        showDeleteDialog = null
                        Toast.makeText(context, "Đã xóa vĩnh viễn ${target.name}", Toast.LENGTH_SHORT).show()
                    }
                ) { Text("Xóa vĩnh viễn") }
            },
            dismissButton = { TextButton(onClick = { showDeleteDialog = null }) { Text("Hủy") } }
        )
    }

    if (showSettingsDialog) {
        var kttText by remember { mutableStateOf(kttDeg.toString()) }
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            title = { Text("Cài đặt tọa độ & Ghi chú ghim") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Hệ tọa độ:", fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("VN2000", "WGS84", "BOTH").forEach { mode ->
                            FilterChip(
                                selected = coordMode == mode,
                                onClick = { coordMode = mode },
                                label = { Text(mode) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = kttText,
                        onValueChange = { kttText = it },
                        label = { Text("Kinh tuyến trục (độ thập phân, VD: 108.25)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = customNote,
                        onValueChange = { customNote = it },
                        label = { Text("Ghi chú ghim vào ảnh (lý trình, hạng mục...)") }
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    kttText.replace(',', '.').toDoubleOrNull()?.let { kttDeg = it }
                    prefs.edit().putString("mode", coordMode).putString("ktt", kttDeg.toString()).putString("note", customNote).apply()
                    showSettingsDialog = false
                }) { Text("Lưu cài đặt") }
            },
            dismissButton = { TextButton(onClick = { showSettingsDialog = false }) { Text("Đóng") } }
        )
    }
}

@SuppressLint("MissingPermission")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectDetailScreen(
    projectDir: File,
    allProjects: List<File>,
    exportDir: File,
    coordMode: String,
    kttDeg: Double,
    muiChieu: Int,
    customNote: String,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    var photos by remember { mutableStateOf(listPhotos(projectDir)) }
    var selectedPaths by remember { mutableStateOf(setOf<String>()) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var isCopyMode by remember { mutableStateOf(false) }
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    var showConfirmDelete by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val fusedLocation = remember { LocationServices.getFusedLocationProviderClient(context) }

    fun refresh() {
        photos = listPhotos(projectDir)
    }

    fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

    fun stamp(file: File, lat: Double?, lon: Double?, accuracy: Float?) {
        val note = listOfNotNull(customNote.takeIf { it.isNotBlank() }, accuracy?.let { "GPS ±${it.toInt()} m" }).joinToString(" | ")
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { WatermarkHelper.applyWatermark(file, projectDir.name, coordMode, lat, lon, kttDeg, muiChieu, note) }.isSuccess
            }
            busy = false
            refresh()
            val msg = if (!ok) "Không đóng dấu được, ảnh gốc vẫn được giữ" else if (lat == null) "Ảnh chưa có toạ độ" else null
            msg?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = pendingPath?.let { File(it) }
        if (ok && file != null && file.exists()) {
            busy = true
            if (granted(Manifest.permission.ACCESS_FINE_LOCATION) || granted(Manifest.permission.ACCESS_COARSE_LOCATION)) {
                val request = CurrentLocationRequest.Builder()
                    .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                    .setMaxUpdateAgeMillis(10_000)
                    .setDurationMillis(15_000)
                    .build()
                fusedLocation.getCurrentLocation(request, null)
                    .addOnSuccessListener { loc -> stamp(file, loc?.latitude, loc?.longitude, loc?.accuracy) }
                    .addOnFailureListener { stamp(file, null, null, null) }
            } else {
                stamp(file, null, null, null)
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (granted(Manifest.permission.CAMERA)) {
            val file = File(projectDir, "${projectDir.name}_${timeStamp()}.jpg")
            pendingPath = file.absolutePath
            cameraLauncher.launch(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file))
        } else {
            Toast.makeText(context, "Cần cấp quyền camera để chụp ảnh", Toast.LENGTH_LONG).show()
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        uris.forEachIndexed { idx, uri ->
            val dest = File(projectDir, "${projectDir.name}_imp_${timeStamp()}_$idx.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output) }
            }
        }
        refresh()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(projectDir.name, color = Color.White, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF1E5B7E)),
                actions = {
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, null, tint = Color.White) }
                }
            )
        },
        bottomBar = {
            if (selectedPaths.isNotEmpty()) {
                BottomAppBar(containerColor = Color(0xFFEAF3F8)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        TextButton(onClick = { isCopyMode = false; showMoveDialog = true }) { Text("Chuyển") }
                        TextButton(onClick = { isCopyMode = true; showMoveDialog = true }) { Text("Sao chép") }
                        TextButton(onClick = {
                            val files = photos.filter { it.absolutePath in selectedPaths }
                            val zip = File(exportDir, "${projectDir.name}_${timeStamp()}.zip")
                            ZipExportHelper.zipFiles(files, zip)
                            shareFile(context, zip, "application/zip")
                        }) { Text("Nén ZIP") }
                        TextButton(onClick = { showConfirmDelete = true }) { Text("Xóa", color = Color.Red) }
                    }
                }
            } else {
                BottomAppBar(containerColor = Color(0xFFEAF3F8)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Button(enabled = !busy, onClick = {
                            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        }) {
                            Icon(Icons.Default.CameraAlt, null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (busy) "Đang xử lý..." else "Chụp ảnh")
                        }
                        OutlinedButton(onClick = { galleryLauncher.launch("image/*") }) {
                            Icon(Icons.Default.PhotoLibrary, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Từ bộ nhớ")
                        }
                    }
                }
            }
        }
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize().padding(pad).padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(photos) { file ->
                val isSelected = file.absolutePath in selectedPaths
                Box(
                    modifier = Modifier
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            selectedPaths = if (isSelected) selectedPaths - file.absolutePath else selectedPaths + file.absolutePath
                        }
                ) {
                    Image(
                        painter = rememberAsyncImagePainter(file),
                        contentDescription = file.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (isSelected) {
                        Box(modifier = Modifier.fillMaxSize().background(Color(0x661E5B7E)))
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)
                        )
                    }
                }
            }
        }
    }

    if (showConfirmDelete) {
        AlertDialog(
            onDismissRequest = { showConfirmDelete = false },
            title = { Text("Xóa ${selectedPaths.size} ảnh?") },
            text = { Text("Không thể hoàn tác.") },
            confirmButton = {
                TextButton(onClick = {
                    photos.filter { it.absolutePath in selectedPaths }.forEach { it.delete() }
                    selectedPaths = emptySet()
                    showConfirmDelete = false
                    refresh()
                }) { Text("Xóa", color = Color.Red) }
            },
            dismissButton = { TextButton(onClick = { showConfirmDelete = false }) { Text("Hủy") } }
        )
    }

    if (showMoveDialog) {
        AlertDialog(
            onDismissRequest = { showMoveDialog = false },
            title = { Text(if (isCopyMode) "Sao chép sang công trình" else "Chuyển sang công trình") },
            text = {
                Column {
                    if (allProjects.isEmpty()) {
                        Text("Chưa có công trình khác.")
                    } else {
                        allProjects.forEach { destDir ->
                            TextButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    photos.filter { it.absolutePath in selectedPaths }.forEach { f ->
                                        var target = File(destDir, f.name)
                                        var i = 1
                                        while (target.exists()) target = File(destDir, "${f.nameWithoutExtension}_${i++}.${f.extension}")
                                        f.copyTo(target)
                                        if (!isCopyMode) f.delete()
                                    }
                                    selectedPaths = emptySet()
                                    showMoveDialog = false
                                    refresh()
                                }
                            ) { Text(destDir.name) }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showMoveDialog = false }) { Text("Hủy") } }
        )
    }
}

private fun listProjects(root: File): List<File> =
    root.listFiles()?.filter { it.isDirectory && !it.name.startsWith("_") }?.sortedBy { it.name } ?: emptyList()

private fun listPhotos(dir: File): List<File> =
    dir.listFiles()?.filter { it.isFile && it.extension.lowercase() in listOf("jpg", "jpeg", "png") }
        ?.sortedByDescending { it.lastModified() } ?: emptyList()

private fun timeStamp(): String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())

private fun shareFile(context: android.content.Context, file: File, mime: String) {
    val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Chia sẻ file ZIP"))
}
