package com.foldersnap.app.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.foldersnap.app.ui.browser.BrowserScreen
import com.foldersnap.app.ui.camera.CameraScreen
import com.foldersnap.app.ui.viewer.ImageViewerScreen
import com.foldersnap.app.ui.move.MovePickerScreen
import com.foldersnap.app.ui.settings.SettingsScreen

@Composable
fun NavGraph() {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = "browser?path="
    ) {
        // Browser screen (handles viewing nested directories and images)
        composable(
            route = "browser?path={path}",
            arguments = listOf(
                navArgument("path") {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        ) { backStackEntry ->
            val path = backStackEntry.arguments?.getString("path") ?: ""
            BrowserScreen(
                relativePath = path,
                onNavigateToFolder = { subPath ->
                    val encoded = Uri.encode(subPath)
                    navController.navigate("browser?path=$encoded")
                },
                onNavigateToCamera = { currentPath ->
                    val encoded = Uri.encode(currentPath)
                    navController.navigate("camera/$encoded")
                },
                onNavigateToViewer = { currentPath, index ->
                    val encoded = Uri.encode(currentPath)
                    navController.navigate("viewer/$encoded?startIndex=$index")
                },
                onNavigateToMovePicker = { items ->
                    // Encode list of items (could be multiple absolute paths or relative paths separated by '|')
                    val encodedItems = Uri.encode(items.joinToString("|"))
                    navController.navigate("movePicker?sourceItems=$encodedItems")
                },
                onNavigateToSettings = {
                    navController.navigate("settings")
                },
                onNavigateBack = {
                    if (navController.previousBackStackEntry != null) {
                        navController.popBackStack()
                    }
                }
            )
        }

        // Camera screen
        composable(
            route = "camera/{path}",
            arguments = listOf(
                navArgument("path") {
                    type = NavType.StringType
                }
            )
        ) { backStackEntry ->
            val path = backStackEntry.arguments?.getString("path") ?: ""
            CameraScreen(
                relativePath = path,
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }

        // Image Viewer screen
        composable(
            route = "viewer/{path}?startIndex={startIndex}",
            arguments = listOf(
                navArgument("path") {
                    type = NavType.StringType
                },
                navArgument("startIndex") {
                    type = NavType.IntType
                    defaultValue = 0
                }
            )
        ) { backStackEntry ->
            val path = backStackEntry.arguments?.getString("path") ?: ""
            val startIndex = backStackEntry.arguments?.getInt("startIndex") ?: 0
            ImageViewerScreen(
                relativePath = path,
                startIndex = startIndex,
                onNavigateToMovePicker = { items ->
                    val encodedItems = Uri.encode(items.joinToString("|"))
                    navController.navigate("movePicker?sourceItems=$encodedItems")
                },
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }

        // Move Picker screen
        composable(
            route = "movePicker?sourceItems={sourceItems}",
            arguments = listOf(
                navArgument("sourceItems") {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        ) { backStackEntry ->
            val sourceItemsString = backStackEntry.arguments?.getString("sourceItems") ?: ""
            val sourceItems = if (sourceItemsString.isNotEmpty()) {
                sourceItemsString.split("|")
            } else {
                emptyList()
            }
            MovePickerScreen(
                sourceItems = sourceItems,
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }

        // Settings screen
        composable(route = "settings") {
            SettingsScreen(
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }
    }
}
