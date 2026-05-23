package com.foldersnap.app.ui.browser

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.foldersnap.app.R
import com.foldersnap.app.data.local.SettingsDataStore
import com.foldersnap.app.data.model.BrowserItem
import com.foldersnap.app.data.model.FolderNode
import com.foldersnap.app.data.model.PhotoItem
import com.foldersnap.app.data.model.SortOption
import com.foldersnap.app.data.repository.ProjectRepository
import com.foldersnap.app.data.repository.MetadataRepository
import com.foldersnap.app.util.FileUtils
import com.foldersnap.app.util.PermissionHelper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.BadgedBox
import androidx.compose.material.icons.filled.FilterList
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

@Composable
fun BrowserScreen(
    relativePath: String,
    onNavigateToFolder: (String) -> Unit,
    onNavigateToCamera: (String) -> Unit,
    onNavigateToViewer: (String, Int) -> Unit,
    onNavigateToMovePicker: (List<String>) -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val metadataRepository = remember {
        MetadataRepository(com.foldersnap.app.data.local.AppDatabase.getInstance(context).metadataDao())
    }
    val repository = remember { ProjectRepository(context, metadataRepository) }
    val settingsDataStore = remember { SettingsDataStore(context) }

    val viewModel: BrowserViewModel = viewModel(
        factory = BrowserViewModelFactory(
            application = context.applicationContext as Application,
            repository = repository,
            metadataRepository = metadataRepository,
            settingsDataStore = settingsDataStore,
            relativePath = relativePath
        )
    )

    val uiState by viewModel.uiState.collectAsState()
    
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var folderToDeletePath by remember { mutableStateOf<String?>(null) }
    var folderToRename by remember { mutableStateOf<String?>(null) } // holds relativePath of folder
    var folderToRenameCurrentName by remember { mutableStateOf("") }
    
    var showSortMenu by remember { mutableStateOf(false) }
    var showFabMenu by remember { mutableStateOf(false) }
    
    var showFilterSheet by remember { mutableStateOf(false) }
    val filterSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var hasStoragePermission by remember { mutableStateOf(PermissionHelper.hasStoragePermission(context)) }

    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions.values.all { it }
        hasStoragePermission = granted
        if (granted) {
            viewModel.refresh()
        }
    }

    // Refresh content on start or when path changes
    LaunchedEffect(relativePath, hasStoragePermission) {
        if (hasStoragePermission) {
            viewModel.refresh()
        }
    }

    // Refresh content on resume (e.g. returning from CameraScreen)
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                if (hasStoragePermission) {
                    viewModel.refresh()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Handle system back press during selection mode
    if (uiState.isSelectionMode) {
        BackHandler {
            viewModel.clearSelection()
        }
    }

    var showLoadingIndicator by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.isLoading) {
        if (uiState.isLoading) {
            delay(300)
            showLoadingIndicator = true
        } else {
            showLoadingIndicator = false
        }
    }

    Scaffold(
        topBar = {
            if (uiState.isSelectionMode) {
                // Selection Mode Action Bar
                TopAppBar(
                    title = { Text(text = "已选择 ${uiState.selectedItems.size} 项") },
                    navigationIcon = {
                        IconButton(onClick = { viewModel.clearSelection() }) {
                            Icon(Icons.Default.Close, contentDescription = "取消选择")
                        }
                    },
                    actions = {
                        IconButton(onClick = { viewModel.selectAll() }) {
                            Icon(Icons.Default.SelectAll, contentDescription = "全选")
                        }
                        IconButton(onClick = {
                            onNavigateToMovePicker(uiState.selectedItems.toList())
                            viewModel.clearSelection()
                        }) {
                            Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = "移动")
                        }
                        var showDeleteSelectedConfirm by remember { mutableStateOf(false) }
                        IconButton(onClick = {
                            if (uiState.settings.deleteConfirmation) {
                                showDeleteSelectedConfirm = true
                            } else {
                                viewModel.deleteSelectedItems()
                            }
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "删除")
                        }

                        if (showDeleteSelectedConfirm) {
                            androidx.compose.material3.AlertDialog(
                                onDismissRequest = { showDeleteSelectedConfirm = false },
                                title = { Text("确认删除已选项目") },
                                text = { Text("您确定要删除所有已选的照片和文件夹吗？此操作不可恢复。") },
                                confirmButton = {
                                    TextButton(
                                        onClick = {
                                            viewModel.deleteSelectedItems()
                                            showDeleteSelectedConfirm = false
                                        }
                                    ) {
                                        Text("删除", color = MaterialTheme.colorScheme.error)
                                    }
                                },
                                dismissButton = {
                                    TextButton(onClick = { showDeleteSelectedConfirm = false }) {
                                        Text("取消")
                                    }
                                }
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            } else {
                // Normal Large Top App Bar
                LargeTopAppBar(
                    title = {
                        Column {
                            Text(
                                text = if (relativePath.isEmpty()) "FolderSnap" else relativePath.substringAfterLast('/'),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    },
                    navigationIcon = {
                        if (relativePath.isNotEmpty()) {
                            IconButton(onClick = onNavigateBack) {
                                 Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { showFilterSheet = true }) {
                            if (uiState.filter.isActive) {
                                BadgedBox(
                                    badge = {
                                        Badge(
                                            containerColor = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(6.dp)
                                        )
                                    }
                                ) {
                                    Icon(Icons.Default.FilterList, contentDescription = "筛选")
                                }
                            } else {
                                Icon(Icons.Default.FilterList, contentDescription = "筛选")
                            }
                        }

                        IconButton(onClick = { viewModel.refresh() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "刷新")
                        }
                        IconButton(onClick = { showSortMenu = true }) {
                             Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "排序")
                        }
                        IconButton(onClick = onNavigateToSettings) {
                            Icon(Icons.Default.Settings, contentDescription = "设置")
                        }

                        // Sort Menu Dropdown
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            SortOption.values().forEach { option ->
                                val name = when (option) {
                                    SortOption.NAME_ASC -> "名称 (A-Z)"
                                    SortOption.NAME_DESC -> "名称 (Z-A)"
                                    SortOption.DATE_NEWEST -> "日期 (新到旧)"
                                    SortOption.DATE_OLDEST -> "日期 (旧到新)"
                                    SortOption.SIZE_LARGEST -> "大小 (大到小)"
                                    SortOption.SIZE_SMALLEST -> "大小 (小到大)"
                                }
                                DropdownMenuItem(
                                    text = { Text(name) },
                                    onClick = {
                                        viewModel.updateSortOption(option)
                                        showSortMenu = false
                                    },
                                    trailingIcon = if (uiState.settings.defaultSort == option) {
                                        { Icon(Icons.Default.Check, contentDescription = null) }
                                    } else null
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.largeTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            }
        },
        floatingActionButton = {
            if (!uiState.isSelectionMode) {
                Column(horizontalAlignment = Alignment.End) {
                    if (showFabMenu) {
                        FloatingActionButton(
                            onClick = {
                                showCreateFolderDialog = true
                                showFabMenu = false
                            },
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.padding(bottom = 12.dp)
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Folder, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.action_create_folder))
                            }
                        }
                        
                        FloatingActionButton(
                            onClick = {
                                onNavigateToCamera(relativePath)
                                showFabMenu = false
                            },
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.padding(bottom = 12.dp)
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.CameraAlt, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.action_open_camera))
                            }
                        }
                    }

                    FloatingActionButton(
                        onClick = { showFabMenu = !showFabMenu },
                        containerColor = MaterialTheme.colorScheme.primary
                    ) {
                        Icon(
                            if (showFabMenu) Icons.Default.Close else Icons.Default.Add,
                            contentDescription = "操作菜单",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (!hasStoragePermission) {
                // Beautiful permission rationale card
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderZip,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(72.dp)
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Text(
                        text = "需要读取存储权限",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "FolderSnap 需要读取存储空间以加载您以前拍摄的照片和项目文件夹。由于本应用完全离线运行，所有照片均安全存储在您手机本地的 Pictures 目录中。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        lineHeight = 22.sp
                    )
                    Spacer(modifier = Modifier.height(32.dp))
                    Button(
                        onClick = {
                            storagePermissionLauncher.launch(PermissionHelper.STORAGE_PERMISSIONS)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("授予存储权限", fontWeight = FontWeight.Bold)
                    }
                }
            } else if (uiState.isLoading && uiState.items.isEmpty()) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else {
                val folders = uiState.items.filterIsInstance<BrowserItem.FolderItem>()
                val images = uiState.items.filterIsInstance<BrowserItem.ImageItem>()
                AnimatedVisibility(
                    visible = showLoadingIndicator,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                ) {
                    androidx.compose.material3.LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (folders.isEmpty() && images.isEmpty()) {
                    // Empty state representation
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (relativePath.isEmpty()) {
                                stringResource(R.string.empty_home_message)
                            } else {
                                stringResource(R.string.empty_folder_message)
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            fontWeight = FontWeight.Medium,
                            lineHeight = 24.sp
                        )
                    }
                } else {
                    // Contents Grid/List mixed
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(uiState.settings.gridColumns),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Section A: Breadcrumbs (Always show on top if there is relative path)
                        if (relativePath.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                BreadcrumbsHeader(relativePath = relativePath, onNavigateToFolder = onNavigateToFolder)
                            }
                        }

                        // Section B: Nested Folders (Span full grid width as horizontal cards)
                        if (folders.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    text = "文件夹",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )
                            }
                            
                            items(folders, key = { it.folder.relativePath }, span = { GridItemSpan(maxLineSpan) }) { item ->
                                val isSelected = uiState.selectedItems.contains(item.folder.relativePath)
                                FolderRowCard(
                                    folder = item.folder,
                                    isSelected = isSelected,
                                    isSelectionMode = uiState.isSelectionMode,
                                    onClick = {
                                        if (uiState.isSelectionMode) {
                                            viewModel.toggleSelectItem(item.folder.relativePath)
                                        } else {
                                            onNavigateToFolder(item.folder.relativePath)
                                        }
                                    },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.toggleSelectItem(item.folder.relativePath)
                                    },
                                    onRename = {
                                        folderToRename = item.folder.relativePath
                                        folderToRenameCurrentName = item.folder.name
                                    },
                                    onDelete = {
                                        if (uiState.settings.deleteConfirmation) {
                                            folderToDeletePath = item.folder.relativePath
                                        } else {
                                            viewModel.deleteFolder(item.folder.relativePath)
                                        }
                                    }
                                )
                            }
                        }

                        // Section C: Photos (Standard custom grid cells)
                        if (images.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    text = "照片",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                                )
                            }

                            items(images, key = { it.photo.uri.toString() }) { item ->
                                val index = images.indexOf(item)
                                val isSelected = uiState.selectedItems.contains(item.photo.uri.toString())
                                PhotoGridCard(
                                    photo = item.photo,
                                    isSelected = isSelected,
                                    showName = uiState.settings.showFilename,
                                    hasMetadata = uiState.metadataMap.containsKey(item.photo.displayName),
                                    onClick = {
                                        if (uiState.isSelectionMode) {
                                            viewModel.toggleSelectItem(item.photo.uri.toString())
                                        } else {
                                            onNavigateToViewer(relativePath, index)
                                        }
                                    },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.toggleSelectItem(item.photo.uri.toString())
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Dialog Handlers
        if (folderToDeletePath != null) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { folderToDeletePath = null },
                title = { Text("确认删除文件夹") },
                text = { Text("您确定要删除此文件夹吗？这将递归删除其中的所有照片和子文件夹，此操作不可恢复。") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            folderToDeletePath?.let { viewModel.deleteFolder(it) }
                            folderToDeletePath = null
                        }
                    ) {
                        Text("删除", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { folderToDeletePath = null }) {
                        Text("取消")
                    }
                }
            )
        }

        if (showCreateFolderDialog) {
            CreateFolderDialog(
                onDismiss = { showCreateFolderDialog = false },
                onCreate = { name ->
                    viewModel.createFolder(name)
                    showCreateFolderDialog = false
                }
            )
        }

        folderToRename?.let { oldPath ->
            RenameFolderDialog(
                currentName = folderToRenameCurrentName,
                onDismiss = { folderToRename = null },
                onRename = { newName ->
                    viewModel.renameFolder(oldPath, newName)
                    folderToRename = null
                }
            )
        }

        if (showFilterSheet) {
            FilterBottomSheet(
                activeFilter = uiState.filter,
                availableTags = uiState.availableTags,
                sheetState = filterSheetState,
                onDismiss = { showFilterSheet = false },
                onApplyFilter = { newFilter ->
                    viewModel.updateFilter(newFilter)
                    showFilterSheet = false
                },
                onClearFilter = {
                    viewModel.clearFilter()
                    showFilterSheet = false
                }
            )
        }
    }
}

@Composable
fun BreadcrumbsHeader(
    relativePath: String,
    onNavigateToFolder: (String) -> Unit
) {
    val segments = relativePath.split('/').filter { it.isNotEmpty() }
    
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        TextButton(
            onClick = { onNavigateToFolder("") },
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
        ) {
            Text("根目录", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }

        var accumulated = ""
        segments.forEach { segment ->
            Text(" > ", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
            accumulated = FileUtils.appendPath(accumulated, segment)
            val currentTarget = accumulated
            
            TextButton(
                onClick = { onNavigateToFolder(currentTarget) },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Text(segment, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderRowCard(
    folder: FolderNode,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        colors = CardDefaults.elevatedCardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(16.dp)
        ) {
            Icon(
                Icons.Default.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.label_photos_count, folder.photoCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (folder.subFolderCount > 0) {
                        Text("  •  ", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                        Text(
                            text = stringResource(R.string.label_folders_count, folder.subFolderCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (!isSelectionMode) {
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "选项")
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("重命名") },
                            onClick = {
                                onRename()
                                showMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("删除 (递归)") },
                            onClick = {
                                onDelete()
                                showMenu = false
                            }
                        )
                    }
                }
            } else {
                if (isSelected) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = "已选择",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotoGridCard(
    photo: PhotoItem,
    isSelected: Boolean,
    showName: Boolean,
    hasMetadata: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = photo.uri,
                contentDescription = photo.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(8.dp))
            )

            if (hasMetadata) {
                Badge(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier
                        .size(16.dp)
                        .align(Alignment.TopStart)
                        .padding(4.dp)
                )
            }

            if (showName) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(4.dp)
                ) {
                    Text(
                        text = photo.displayName,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSecondary,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }

            if (isSelected) {
                Badge(
                    containerColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(24.dp)
                        .padding(4.dp)
                        .align(Alignment.TopEnd)
                ) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}
