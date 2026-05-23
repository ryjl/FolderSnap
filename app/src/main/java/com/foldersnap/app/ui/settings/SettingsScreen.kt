package com.foldersnap.app.ui.settings
 
import android.app.Application
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.foldersnap.app.R
import com.foldersnap.app.data.local.SettingsDataStore
import com.foldersnap.app.data.model.SortOption
import com.foldersnap.app.data.repository.ProjectRepository
import com.foldersnap.app.util.FileUtils
import com.foldersnap.app.util.PermissionHelper
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val repository = remember { ProjectRepository(context) }
    val settingsDataStore = remember { SettingsDataStore(context) }

    val viewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModelFactory(
            application = context.applicationContext as Application,
            repository = repository,
            settingsDataStore = settingsDataStore
        )
    )

    val uiState by viewModel.uiState.collectAsState()
    val scope = rememberCoroutineScope()

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val json = viewModel.exportMetadata()
                    context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                        outputStream.write(json.toByteArray())
                    }
                    val count = org.json.JSONObject(json).optJSONArray("metadata")?.length() ?: 0
                    Toast.makeText(context, context.getString(R.string.toast_export_success, count), Toast.LENGTH_LONG).show()
                } catch (e: java.lang.Exception) {
                    Toast.makeText(context, "导出失败: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val json = context.contentResolver.openInputStream(uri)?.use { inputStream ->
                        inputStream.readBytes().toString(Charsets.UTF_8)
                    }
                    if (json != null) {
                        val importedCount = viewModel.importMetadata(json)
                        if (importedCount > 0) {
                            Toast.makeText(context, context.getString(R.string.toast_import_success, importedCount), Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(context, R.string.toast_import_error, Toast.LENGTH_LONG).show()
                        }
                    } else {
                        Toast.makeText(context, R.string.toast_import_error, Toast.LENGTH_LONG).show()
                    }
                } catch (e: java.lang.Exception) {
                    Toast.makeText(context, "导入失败: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
 
    var showThemeDialog by remember { mutableStateOf(false) }
    var showColumnsDialog by remember { mutableStateOf(false) }
    var showSortDialog by remember { mutableStateOf(false) }
    var showCameraDialog by remember { mutableStateOf(false) }
    var showResolutionDialog by remember { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions.values.all { it }
        if (granted) {
            viewModel.updateGeotagging(true)
            Toast.makeText(context, "已成功开启地理位置标记", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "未授予地理位置权限，无法开启标记", Toast.LENGTH_SHORT).show()
            viewModel.updateGeotagging(false)
        }
    }

    Scaffold(
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.title_settings), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // Group 1: Camera settings
            item {
                SettingsHeader(title = stringResource(R.string.setting_group_camera))
            }
            item {
                val currentCamera = when (uiState.settings.defaultCamera) {
                    "BACK" -> "后置摄像头"
                    "FRONT" -> "前置摄像头"
                    else -> "后置摄像头"
                }
                SettingsClickableItem(
                    icon = Icons.Default.CameraAlt,
                    title = stringResource(R.string.setting_camera_default),
                    subtitle = currentCamera,
                    onClick = { showCameraDialog = true }
                )
            }
            item {
                SettingsSwitchItem(
                    icon = Icons.Default.GridOn,
                    title = stringResource(R.string.setting_camera_grid),
                    checked = uiState.settings.showGrid,
                    onCheckedChange = { viewModel.updateShowGrid(it) }
                )
            }
            item {
                SettingsSwitchItem(
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    title = stringResource(R.string.setting_camera_sound),
                    checked = uiState.settings.shutterSound,
                    onCheckedChange = { viewModel.updateShutterSound(it) }
                )
            }
            item {
                SettingsSwitchItem(
                    icon = Icons.Default.MyLocation,
                    title = stringResource(R.string.setting_camera_gps),
                    checked = uiState.settings.geotagging,
                    onCheckedChange = { checked ->
                        if (checked) {
                            if (PermissionHelper.hasLocationPermission(context)) {
                                viewModel.updateGeotagging(true)
                            } else {
                                locationPermissionLauncher.launch(PermissionHelper.LOCATION_PERMISSIONS)
                            }
                        } else {
                            viewModel.updateGeotagging(false)
                        }
                    }
                )
            }
            item {
                val currentResolution = when (uiState.settings.cameraResolution) {
                    "UHD" -> "超清 4K / UHD"
                    "HIGH" -> "超清 4K / UHD"
                    "FHD" -> "高清 1080P / FHD"
                    "HD" -> "标清 720P / HD"
                    else -> "超清 4K / UHD"
                }
                SettingsClickableItem(
                    icon = Icons.Default.Hd,
                    title = "默认拍照分辨率",
                    subtitle = currentResolution,
                    onClick = { showResolutionDialog = true }
                )
            }

            // Divider
            item { SettingsDivider() }

            // Group 2: Display preferences
            item {
                SettingsHeader(title = stringResource(R.string.setting_group_display))
            }
            item {
                val themeLabel = when (uiState.settings.themeMode) {
                    "SYSTEM" -> "跟随系统"
                    "LIGHT" -> "始终亮色"
                    "DARK" -> "始终暗色"
                    else -> "跟随系统"
                }
                SettingsClickableItem(
                    icon = Icons.Default.Palette,
                    title = stringResource(R.string.setting_display_theme),
                    subtitle = themeLabel,
                    onClick = { showThemeDialog = true }
                )
            }
            item {
                SettingsClickableItem(
                    icon = Icons.Default.GridView,
                    title = stringResource(R.string.setting_display_cols),
                    subtitle = "${uiState.settings.gridColumns} 列",
                    onClick = { showColumnsDialog = true }
                )
            }
            item {
                val sortLabel = when (uiState.settings.defaultSort) {
                    SortOption.NAME_ASC -> "名称 (A-Z)"
                    SortOption.NAME_DESC -> "名称 (Z-A)"
                    SortOption.DATE_NEWEST -> "日期 (新到旧)"
                    SortOption.DATE_OLDEST -> "日期 (旧到新)"
                    SortOption.SIZE_LARGEST -> "大小 (大到小)"
                    SortOption.SIZE_SMALLEST -> "大小 (小到大)"
                }
                SettingsClickableItem(
                    icon = Icons.AutoMirrored.Filled.Sort,
                    title = stringResource(R.string.setting_display_sort),
                    subtitle = sortLabel,
                    onClick = { showSortDialog = true }
                )
            }
            item {
                SettingsSwitchItem(
                    icon = Icons.Default.TextFields,
                    title = stringResource(R.string.setting_display_filename),
                    checked = uiState.settings.showFilename,
                    onCheckedChange = { viewModel.updateShowFilename(it) }
                )
            }

            // Divider
            item { SettingsDivider() }

            // Group 3: Storage Stats
            item {
                SettingsHeader(title = stringResource(R.string.setting_group_storage))
            }
            item {
                SettingsTextItem(
                    icon = Icons.Default.FolderOpen,
                    title = stringResource(R.string.setting_storage_path),
                    value = uiState.baseStoragePath.ifEmpty { "Pictures/FolderSnap/" }
                )
            }
            item {
                SettingsTextItem(
                    icon = Icons.Default.Storage,
                    title = stringResource(R.string.setting_storage_used),
                    value = FileUtils.formatFileSize(uiState.totalPhotosSize)
                )
            }
            item {
                SettingsTextItem(
                    icon = Icons.Default.PhotoLibrary,
                    title = stringResource(R.string.setting_storage_photos),
                    value = "${uiState.photosCount} 张"
                )
            }
            item {
                SettingsTextItem(
                    icon = Icons.Default.Folder,
                    title = stringResource(R.string.setting_storage_folders),
                    value = "${uiState.foldersCount} 个"
                )
            }
            item {
                SettingsClickableItem(
                    icon = Icons.Default.Upload,
                    title = stringResource(R.string.setting_export_metadata),
                    subtitle = stringResource(R.string.setting_export_metadata_desc),
                    onClick = {
                        val sdf = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.getDefault())
                        val defaultFilename = "foldersnap_metadata_${sdf.format(java.util.Date())}.json"
                        exportLauncher.launch(defaultFilename)
                    }
                )
            }
            item {
                SettingsClickableItem(
                    icon = Icons.Default.Download,
                    title = stringResource(R.string.setting_import_metadata),
                    subtitle = stringResource(R.string.setting_import_metadata_desc),
                    onClick = {
                        importLauncher.launch(arrayOf("application/json"))
                    }
                )
            }

            // Divider
            item { SettingsDivider() }

            // Group 4: About & Interactions
            item {
                SettingsHeader(title = stringResource(R.string.setting_group_about))
            }
            item {
                SettingsSwitchItem(
                    icon = Icons.Default.DeleteOutline,
                    title = stringResource(R.string.setting_about_confirm),
                    checked = uiState.settings.deleteConfirmation,
                    onCheckedChange = { viewModel.updateDeleteConfirmation(it) }
                )
            }
            item {
                SettingsSwitchItem(
                    icon = Icons.Default.Vibration,
                    title = stringResource(R.string.setting_about_haptic),
                    checked = uiState.settings.hapticFeedback,
                    onCheckedChange = { viewModel.updateHapticFeedback(it) }
                )
            }
            item {
                SettingsTextItem(
                    icon = Icons.Default.Info,
                    title = stringResource(R.string.setting_about_version),
                    value = "v2.0.0 (Build 20260522)"
                )
            }
        }
    }

    // Camera Facing Dialog
    if (showCameraDialog) {
        val options = listOf("BACK" to "后置摄像头", "FRONT" to "前置摄像头")
        AlertDialog(
            onDismissRequest = { showCameraDialog = false },
            title = { Text("默认摄像头") },
            text = {
                Column {
                    options.forEach { (value, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.updateDefaultCamera(value)
                                    showCameraDialog = false
                                }
                                .padding(vertical = 12.dp, horizontal = 8.dp)
                        ) {
                            RadioButton(
                                selected = uiState.settings.defaultCamera == value,
                                onClick = {
                                    viewModel.updateDefaultCamera(value)
                                    showCameraDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCameraDialog = false }) { Text("关闭") }
            }
        )
    }

    // Resolution Selector Dialog
    if (showResolutionDialog) {
        val options = listOf(
            "UHD" to "超清 4K / UHD (最高解析度，适合文字归档)",
            "FHD" to "高清 1080P / FHD (清晰度佳，适合标准文件)",
            "HD" to "标清 720P / HD (文件较小，适合快速预览)"
        )
        AlertDialog(
            onDismissRequest = { showResolutionDialog = false },
            title = { Text("默认拍照分辨率") },
            text = {
                Column {
                    options.forEach { (value, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.updateCameraResolution(value)
                                    showResolutionDialog = false
                                }
                                .padding(vertical = 12.dp, horizontal = 8.dp)
                        ) {
                            RadioButton(
                                selected = uiState.settings.cameraResolution == value || (value == "UHD" && uiState.settings.cameraResolution == "HIGH"),
                                onClick = {
                                    viewModel.updateCameraResolution(value)
                                    showResolutionDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showResolutionDialog = false }) { Text("关闭") }
            }
        )
    }

    // Theme Selector Dialog
    if (showThemeDialog) {
        val options = listOf("SYSTEM" to "跟随系统", "LIGHT" to "始终亮色", "DARK" to "始终暗色")
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("主题模式") },
            text = {
                Column {
                    options.forEach { (value, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.updateThemeMode(value)
                                    showThemeDialog = false
                                }
                                .padding(vertical = 12.dp, horizontal = 8.dp)
                        ) {
                            RadioButton(
                                selected = uiState.settings.themeMode == value,
                                onClick = {
                                    viewModel.updateThemeMode(value)
                                    showThemeDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) { Text("关闭") }
            }
        )
    }

    // Columns Selector Dialog
    if (showColumnsDialog) {
        val options = listOf(2, 3, 4)
        AlertDialog(
            onDismissRequest = { showColumnsDialog = false },
            title = { Text("缩略图列数") },
            text = {
                Column {
                    options.forEach { cols ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.updateGridColumns(cols)
                                    showColumnsDialog = false
                                }
                                .padding(vertical = 12.dp, horizontal = 8.dp)
                        ) {
                            RadioButton(
                                selected = uiState.settings.gridColumns == cols,
                                onClick = {
                                    viewModel.updateGridColumns(cols)
                                    showColumnsDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("$cols 列")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showColumnsDialog = false }) { Text("关闭") }
            }
        )
    }

    // Sort Selector Dialog
    if (showSortDialog) {
        AlertDialog(
            onDismissRequest = { showSortDialog = false },
            title = { Text("默认排序") },
            text = {
                Column {
                    SortOption.values().forEach { option ->
                        val label = when (option) {
                            SortOption.NAME_ASC -> "名称 (A-Z)"
                            SortOption.NAME_DESC -> "名称 (Z-A)"
                            SortOption.DATE_NEWEST -> "日期 (新到旧)"
                            SortOption.DATE_OLDEST -> "日期 (旧到新)"
                            SortOption.SIZE_LARGEST -> "大小 (大到小)"
                            SortOption.SIZE_SMALLEST -> "大小 (小到大)"
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.updateDefaultSort(option)
                                    showSortDialog = false
                                }
                                .padding(vertical = 12.dp, horizontal = 8.dp)
                        ) {
                            RadioButton(
                                selected = uiState.settings.defaultSort == option,
                                onClick = {
                                    viewModel.updateDefaultSort(option)
                                    showSortDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSortDialog = false }) { Text("关闭") }
            }
        )
    }
}

@Composable
fun SettingsHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, top = 20.dp, bottom = 8.dp)
    )
}

@Composable
fun SettingsClickableItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(vertical = 16.dp, horizontal = 24.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
        }
    }
}

@Composable
fun SettingsSwitchItem(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 24.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        }
    }
}

@Composable
fun SettingsTextItem(
    icon: ImageVector,
    title: String,
    value: String
) {
    Surface(
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(vertical = 16.dp, horizontal = 24.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        color = MaterialTheme.colorScheme.outlineVariant
    )
}
