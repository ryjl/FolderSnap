package com.foldersnap.app.ui.move

import android.app.Application
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.foldersnap.app.R
import com.foldersnap.app.data.repository.ProjectRepository
import com.foldersnap.app.ui.browser.CreateFolderDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MovePickerScreen(
    sourceItems: List<String>,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val repository = remember { ProjectRepository(context) }

    val viewModel: MovePickerViewModel = viewModel(
        factory = MovePickerViewModelFactory(
            application = context.applicationContext as Application,
            repository = repository,
            sourceItems = sourceItems
        )
    )

    val uiState by viewModel.uiState.collectAsState()
    var showCreateFolderDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_move_picker)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.Close, contentDescription = "取消", tint = MaterialTheme.colorScheme.onSurface)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateFolderDialog = true },
                containerColor = MaterialTheme.colorScheme.primary
            ) {
                Icon(Icons.Default.CreateNewFolder, contentDescription = "新建文件夹", tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (uiState.isLoading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Tree of Directories
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 80.dp)
                    ) {
                        // 1. Root Folder selector
                        item {
                            val isRootSelected = uiState.selectedTargetPath == ""
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.selectTargetFolder("") }
                                    .background(if (isRootSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Home,
                                    contentDescription = null,
                                    tint = if (isRootSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(
                                    text = "根目录 (Pictures/FolderSnap)",
                                    fontWeight = FontWeight.Bold,
                                    color = if (isRootSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            HorizontalDivider()
                        }

                        // 2. Nested subfolders list (sorted, indented)
                        items(uiState.folders) { node ->
                            val isInvalid = node.lastModified == 1L
                            val isSelected = uiState.selectedTargetPath == node.relativePath
                            
                            // Depth is count of slashes
                            val depth = if (node.relativePath.isEmpty()) 0 else node.relativePath.count { it == '/' } + 1

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isInvalid) {
                                        viewModel.selectTargetFolder(node.relativePath)
                                    }
                                    .background(
                                        when {
                                            isSelected -> MaterialTheme.colorScheme.primaryContainer
                                            isInvalid -> Color.LightGray.copy(alpha = 0.08f)
                                            else -> Color.Transparent
                                        }
                                    )
                                    .padding(vertical = 12.dp, horizontal = 16.dp)
                                    .padding(start = (depth * 20).dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Folder,
                                    contentDescription = null,
                                    tint = when {
                                        isSelected -> MaterialTheme.colorScheme.primary
                                        isInvalid -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                                        else -> MaterialTheme.colorScheme.secondary
                                    },
                                    modifier = Modifier.alpha(if (isInvalid) 0.5f else 1f)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = node.name,
                                    color = when {
                                        isSelected -> MaterialTheme.colorScheme.primary
                                        isInvalid -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                        else -> MaterialTheme.colorScheme.onSurface
                                    },
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier.alpha(if (isInvalid) 0.5f else 1f)
                                )
                            }
                            HorizontalDivider()
                        }
                    }

                    // Move Confirm Bottom Panel
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(16.dp)
                    ) {
                        Button(
                            onClick = {
                                viewModel.executeMove { success ->
                                    if (success) {
                                        Toast.makeText(context, "移动成功", Toast.LENGTH_SHORT).show()
                                        onNavigateBack()
                                    } else {
                                        Toast.makeText(context, "移动失败", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            enabled = uiState.selectedTargetPath != null && !uiState.isMoving,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (uiState.isMoving) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(24.dp))
                            } else {
                                val targetName = if (uiState.selectedTargetPath == "") "根目录" else uiState.selectedTargetPath?.substringAfterLast('/') ?: ""
                                Text(stringResource(R.string.action_move_items_format, sourceItems.size) + " 至 [$targetName]")
                            }
                        }
                    }
                }
            }

            // Create folder dialog
            if (showCreateFolderDialog) {
                val activeTarget = uiState.selectedTargetPath ?: ""
                CreateFolderDialog(
                    onDismiss = { showCreateFolderDialog = false },
                    onCreate = { name ->
                        viewModel.createFolder(activeTarget, name)
                        showCreateFolderDialog = false
                    }
                )
            }
        }
    }
}
