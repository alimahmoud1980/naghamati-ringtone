package com.naghamati.ringtone

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.naghamati.ringtone.storage.RingtoneSetter
import com.naghamati.ringtone.ui.MainScreen
import com.naghamati.ringtone.ui.MainViewModel
import com.naghamati.ringtone.ui.theme.NaghamatiTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            NaghamatiTheme {
                val pickAudioLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        viewModel.loadAudioUri(uri)
                    }
                }

                val legacyStoragePermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) {
                    // Proceed regardless; user can retry or see clear feedback
                }

                MainScreen(
                    viewModel = viewModel,
                    onPickAudio = {
                        // On Android 8-9, proactively request WRITE_EXTERNAL_STORAGE once for public Ringtones folder
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                            val granted = ContextCompat.checkSelfPermission(
                                this,
                                Manifest.permission.WRITE_EXTERNAL_STORAGE
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!granted) {
                                legacyStoragePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                            }
                        }
                        pickAudioLauncher.launch(arrayOf("audio/*", "application/ogg"))
                    },
                    onOpenWriteSettings = {
                        startActivity(RingtoneSetter.buildWriteSettingsIntent(this))
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onPermissionCheckAfterResume()
    }

    override fun onPause() {
        super.onPause()
        viewModel.onActivityPause()
    }
}
