package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.model.CameraControlState
import com.example.ui.screens.CameraLibraryScreen
import com.example.ui.screens.CameraShootingScreen
import com.example.ui.screens.CreateCameraScreen
import com.example.ui.screens.GalleryScreen
import com.example.ui.screens.LightboxScreen
import com.example.ui.theme.MoelzCamTheme
import com.example.ui.viewmodel.MoelzCamViewModel

object Routes {
    const val LIBRARY = "library"
    const val CAMERA = "camera"
    const val CREATE_CAMERA = "create_camera"
    const val GALLERY = "gallery"
    const val LIGHTBOX = "lightbox/{photoId}"
    fun lightbox(photoId: String) = "lightbox/$photoId"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MoelzCamTheme {
                MoelzCamApp()
            }
        }
    }
}

@Composable
fun MoelzCamApp(viewModel: MoelzCamViewModel = viewModel()) {
    val navController = rememberNavController()
    val filteredCameras by viewModel.filteredCameras.collectAsStateWithLifecycle()
    val activeCamera by viewModel.activeCamera.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val controlsMap by viewModel.controlsByCamera.collectAsStateWithLifecycle()
    val photos by viewModel.photos.collectAsStateWithLifecycle()
    val developingCount by viewModel.developingCount.collectAsStateWithLifecycle()
    val isProcessingShot by viewModel.isProcessingShot.collectAsStateWithLifecycle()
    val multiFrameBuffer by viewModel.multiFrameBuffer.collectAsStateWithLifecycle()
    val super8Seconds by viewModel.super8RecordingSeconds.collectAsStateWithLifecycle()
    val basicVideoSeconds by viewModel.basicVideoRecordingSeconds.collectAsStateWithLifecycle()
    val customProfiles by viewModel.customProfiles.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val lightboxPreview by viewModel.lightboxPreview.collectAsStateWithLifecycle()
    val favoriteCameraIds by viewModel.favoriteCameraIds.collectAsStateWithLifecycle()

    NavHost(
        navController = navController,
        startDestination = Routes.LIBRARY
    ) {
        composable(Routes.LIBRARY) {
            CameraLibraryScreen(
                cameras = filteredCameras,
                activeCameraId = activeCamera.id,
                searchQuery = searchQuery,
                selectedCategory = selectedCategory,
                developingCount = developingCount,
                photoCount = photos.size,
                favoriteCameraIds = favoriteCameraIds,
                onSearchChange = viewModel::updateSearchQuery,
                onCategorySelect = viewModel::selectCategory,
                onToggleFavorite = viewModel::toggleFavoriteCamera,
                onDeleteCustomCamera = viewModel::deleteCustomCamera,
                onCreateCamera = {
                    navController.navigate(Routes.CREATE_CAMERA) {
                        launchSingleTop = true
                    }
                },
                onUseCamera = { spec ->
                    viewModel.selectCamera(spec.id)
                    navController.navigate(Routes.CAMERA) {
                        launchSingleTop = true
                    }
                },
                onOpenActiveCamera = {
                    navController.navigate(Routes.CAMERA) {
                        launchSingleTop = true
                    }
                },
                onOpenGallery = {
                    navController.navigate(Routes.GALLERY) {
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(Routes.CREATE_CAMERA) {
            CreateCameraScreen(
                onSaveCamera = { profile ->
                    viewModel.saveCustomCamera(profile) {
                        if (!navController.popBackStack(Routes.LIBRARY, inclusive = false)) {
                            navController.navigate(Routes.LIBRARY)
                        }
                    }
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.CAMERA) {
            val defaultRoll = if (activeCamera.id == "gr-d") "pos" else "xpro_slide"
            val activeControls = controlsMap[activeCamera.id]
                ?: CameraControlState(activeCamera.id, filmRollId = defaultRoll)
            val activeCustomProfile = customProfiles.firstOrNull { it.id == activeCamera.id }
            CameraShootingScreen(
                spec = activeCamera,
                controls = activeControls,
                developingCount = developingCount,
                isProcessingShot = isProcessingShot,
                multiFrameBuffer = multiFrameBuffer,
                super8RecordingSeconds = super8Seconds,
                customProfile = activeCustomProfile,
                basicVideoRecordingSeconds = basicVideoSeconds,
                toastMessage = toastMessage,
                onUpdateControls = { transform ->
                    viewModel.updateControls(activeCamera.id, transform)
                },
                onRawPhotoCaptured = viewModel::onRawPhotoCaptured,
                onSupersamplerBurstFrames = viewModel::onSupersamplerBurstFrames,
                onStartSuper8 = viewModel::startSuper8Recording,
                onAppendSuper8Frame = viewModel::appendSuper8RawFrame,
                onUpdateSuper8Elapsed = viewModel::updateSuper8Elapsed,
                onFinishSuper8 = viewModel::finishSuper8Recording,
                onStartBasicVideo = viewModel::startBasicVideoRecording,
                onAppendBasicVideoFrame = viewModel::appendBasicVideoRawFrame,
                onUpdateBasicVideoElapsed = viewModel::updateBasicVideoElapsed,
                onFinishBasicVideo = viewModel::finishBasicVideoRecording,
                onImportPhotoUri = viewModel::importPhotoFromUri,
                onGenerateSampleScene = viewModel::generateSampleSceneBitmap,
                onOpenLibrary = {
                    if (!navController.popBackStack(Routes.LIBRARY, inclusive = false)) {
                        navController.navigate(Routes.LIBRARY)
                    }
                },
                onOpenGallery = {
                    navController.navigate(Routes.GALLERY) {
                        launchSingleTop = true
                    }
                },
                onClearToast = viewModel::clearToast,
                onHardwareBokehStateChanged = viewModel::updateHardwareBokehActive
            )
        }

        composable(Routes.GALLERY) {
            GalleryScreen(
                photos = photos,
                toastMessage = toastMessage,
                onBackToCamera = {
                    if (!navController.popBackStack()) {
                        navController.navigate(Routes.CAMERA)
                    }
                },
                onSaveToDevice = viewModel::savePhotoToDevice,
                onSharePhoto = viewModel::sharePhoto,
                onDeletePhoto = viewModel::deletePhoto,
                onOpenLightbox = { photo ->
                    navController.navigate(Routes.lightbox(photo.id))
                },
                onClearToast = viewModel::clearToast
            )
        }

        composable(
            route = Routes.LIGHTBOX,
            arguments = listOf(navArgument("photoId") { type = NavType.StringType })
        ) { entry ->
            val photoId = entry.arguments?.getString("photoId")
            val photo = photos.firstOrNull { it.id == photoId }
            if (photo != null) {
                LightboxScreen(
                    photo = photo,
                    previewBitmap = lightboxPreview,
                    isSaving = isProcessingShot,
                    onRenderPreview = { ap -> viewModel.renderLightboxPreview(photo, ap) },
                    onSaveNewCopy = { ap ->
                        viewModel.saveLightboxCopy(photo, ap) {
                            navController.popBackStack()
                        }
                    },
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}
