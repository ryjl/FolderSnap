package com.foldersnap.app.ui.viewer

import android.app.Application
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.foldersnap.app.data.local.SettingsDataStore
import com.foldersnap.app.data.repository.ProjectRepository
import kotlinx.coroutines.launch

import android.widget.Toast
import com.foldersnap.app.R
import com.foldersnap.app.data.local.AppDatabase
import com.foldersnap.app.data.repository.MetadataRepository

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ImageViewerScreen(
    relativePath: String,
    startIndex: Int,
    onNavigateToMovePicker: (List<String>) -> Unit,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current

    val db = remember { AppDatabase.getInstance(context) }
    val metadataRepository = remember { MetadataRepository(db.metadataDao()) }
    val repository = remember { ProjectRepository(context, metadataRepository) }
    val settingsDataStore = remember { SettingsDataStore(context) }

    val viewModel: ImageViewerViewModel = viewModel(
        factory = ImageViewerViewModelFactory(
            application = context.applicationContext as Application,
            repository = repository,
            metadataRepository = metadataRepository,
            settingsDataStore = settingsDataStore,
            folderRelativePath = relativePath
        )
    )

    val uiState by viewModel.uiState.collectAsState()

    var showDetailsSheet by remember { mutableStateOf(false) }
    var showMetadataSheet by remember { mutableStateOf(false) }
    val metadataSheetState = rememberModalBottomSheetState()
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }

    val folderRelativePath = viewModel.folderRelativePath
    val prefix = remember(folderRelativePath) {
        com.foldersnap.app.util.FileUtils.generateFilePrefix(folderRelativePath)
    }
    
    // Toggle full immersive mode
    var isImmersive by remember { mutableStateOf(false) }

    if (uiState.isLoading) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color.White)
        }
        return
    }

    val photos = uiState.photos
    if (photos.isEmpty()) {
        LaunchedEffect(Unit) {
            onNavigateBack()
        }
        return
    }

    val pagerState = rememberPagerState(initialPage = startIndex.coerceIn(0, photos.size - 1)) {
        photos.size
    }

    val currentPhoto = photos.getOrNull(pagerState.currentPage)

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            AnimatedVisibility(
                visible = !isImmersive,
                enter = fadeIn() + slideInVertically(initialOffsetY = { -it }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { -it })
            ) {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = currentPhoto?.displayName ?: "",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${pagerState.currentPage + 1} / ${photos.size}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.7f)
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = Color.White)
                        }
                    },
                    actions = {
                        IconButton(onClick = { showRenameDialog = true }) {
                            Icon(Icons.Default.Edit, contentDescription = "重命名", tint = Color.White)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black.copy(alpha = 0.6f))
                )
            }
        },
        bottomBar = {
            AnimatedVisibility(
                visible = !isImmersive,
                enter = fadeIn() + slideInVertically(initialOffsetY = { it }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { it })
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(vertical = 16.dp, horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 1. Photo details Sheet toggle
                    IconButton(
                        onClick = { showDetailsSheet = true },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Info, contentDescription = "详情", tint = Color.White)
                            Text("详情", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    // 1.5. Photo annotation sheet toggle
                    IconButton(
                        onClick = { showMetadataSheet = true },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            val hasMetadata = currentPhoto?.let { photo ->
                                val meta = uiState.metadataMap[photo.displayName]
                                meta != null && (meta.tagList.isNotEmpty() || meta.rating > 0 || meta.comment.isNotEmpty())
                            } ?: false

                            if (hasMetadata) {
                                BadgedBox(
                                    badge = { Badge(containerColor = MaterialTheme.colorScheme.primary) }
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Label, contentDescription = "标注", tint = Color.White)
                                }
                            } else {
                                Icon(Icons.AutoMirrored.Filled.Label, contentDescription = "标注", tint = Color.White)
                            }
                            Text("标注", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    // 2. Move file target picker trigger
                    IconButton(
                        onClick = {
                            currentPhoto?.let { photo ->
                                onNavigateToMovePicker(listOf(photo.uri.toString()))
                            }
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                             Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = "移动", tint = Color.White)
                            Text("移动", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    // 3. Delete Photo
                    IconButton(
                        onClick = {
                            if (uiState.settings.deleteConfirmation) {
                                showDeleteConfirmDialog = true
                            } else {
                                currentPhoto?.let { photo ->
                                    viewModel.deletePhoto(photo) {
                                        if (photos.size <= 1) onNavigateBack()
                                    }
                                }
                            }
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Delete, contentDescription = "删除", tint = MaterialTheme.colorScheme.error)
                            Text("删除", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                        }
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
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val photo = photos[page]
                ZoomableImageContainer(
                    photoUri = photo.uri,
                    onTap = { isImmersive = !isImmersive }
                )
            }
        }

        // Details bottom sheet
        if (showDetailsSheet && currentPhoto != null) {
            PhotoDetailSheet(
                photo = currentPhoto,
                metadata = uiState.metadataMap[currentPhoto.displayName],
                onDismiss = { showDetailsSheet = false }
            )
        }

        // Metadata Editor bottom sheet
        if (showMetadataSheet && currentPhoto != null) {
            MetadataEditorSheet(
                displayName = currentPhoto.displayName,
                initialMetadata = uiState.metadataMap[currentPhoto.displayName],
                availableTags = uiState.availableTags,
                sheetState = metadataSheetState,
                onDismiss = { showMetadataSheet = false },
                onSave = { meta ->
                    viewModel.savePhotoMetadata(meta)
                    showMetadataSheet = false
                    Toast.makeText(context, context.getString(R.string.toast_metadata_saved), Toast.LENGTH_SHORT).show()
                }
            )
        }

        // Delete Confirm Dialog
        if (showDeleteConfirmDialog && currentPhoto != null) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirmDialog = false },
                title = { Text("确认删除照片吗？") },
                text = { Text("此操作将从物理存储空间中永久删除该照片，无法撤销。") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showDeleteConfirmDialog = false
                            viewModel.deletePhoto(currentPhoto) {
                                if (photos.size <= 1) onNavigateBack()
                            }
                        }
                    ) {
                        Text("确定", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirmDialog = false }) {
                        Text("取消")
                    }
                }
            )
        }

        // Rename Dialog
        if (showRenameDialog && currentPhoto != null) {
            val extension = remember(currentPhoto) { currentPhoto.displayName.substringAfterLast('.', "jpg") }
            var customNameInput by remember(currentPhoto) {
                val nameWithoutExtension = currentPhoto.displayName.substringBeforeLast('.')
                val extracted = if (nameWithoutExtension.startsWith("${prefix}_")) {
                    nameWithoutExtension.substring("${prefix}_".length)
                } else {
                    nameWithoutExtension
                }
                mutableStateOf(extracted)
            }

            val isValidName = remember(customNameInput) {
                com.foldersnap.app.util.FileUtils.isValidFolderName(customNameInput.trim())
            }

            AlertDialog(
                onDismissRequest = { showRenameDialog = false },
                title = { Text("重命名照片") },
                text = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "为了方便在电脑上整理，重命名会保留文件夹前缀（当前前缀：$prefix）。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        OutlinedTextField(
                            value = customNameInput,
                            onValueChange = { customNameInput = it },
                            label = { Text("自定义名称") },
                            isError = !isValidName,
                            singleLine = true,
                            supportingText = {
                                if (!isValidName) {
                                    Text(
                                        text = "名称不能为空，且不能包含非法字符 / \\ : * ? \" < > |",
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "新文件名预览：",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (customNameInput.isNotBlank()) "${prefix}_${customNameInput.trim()}.${extension}" else "名称不能为空",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isValidName) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (isValidName) {
                                viewModel.renamePhoto(currentPhoto, customNameInput.trim()) { success, newName ->
                                    if (success) {
                                        Toast.makeText(context, "重命名成功", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, "重命名失败", Toast.LENGTH_SHORT).show()
                                    }
                                }
                                showRenameDialog = false
                            }
                        },
                        enabled = isValidName
                    ) {
                        Text("确定")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showRenameDialog = false }) {
                        Text("取消")
                    }
                }
            )
        }
    }
}

@Composable
fun ZoomableImageContainer(
    photoUri: android.net.Uri,
    onTap: () -> Unit
) {
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    val transformState = rememberTransformableState { zoomChange, offsetChange, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 5f)
        offset = if (scale > 1f) offset + offsetChange else Offset.Zero
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    },
                    onTap = { onTap() }
                )
            }
            .transformable(state = transformState)
    ) {
        AsyncImage(
            model = photoUri,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y
                )
        )
    }
}
