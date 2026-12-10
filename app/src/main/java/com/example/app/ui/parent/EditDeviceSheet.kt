package com.example.app.ui.parent

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.DeviceHardwareCatalog
import com.example.app.domain.model.PhoneFinishPalette
import com.example.app.ui.components.AvatarImageCodec
import com.example.app.ui.components.DevicePreviewCard
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditDeviceSheet(
    device: ChildDeviceDashboardState,
    isSaving: Boolean,
    errorMessage: String? = null,
    onSave: (
        childDeviceId: String,
        deviceName: String,
        productName: String,
        phoneFinish: String,
        devicePhotoBase64: String
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val policy = device.policy

    var deviceName by rememberSaveable(policy.childDeviceId, policy.deviceName) {
        mutableStateOf(policy.deviceName)
    }
    var productName by rememberSaveable(policy.childDeviceId, policy.productName) {
        mutableStateOf(policy.productName)
    }
    var phoneFinish by rememberSaveable(policy.childDeviceId, policy.phoneFinish) {
        mutableStateOf(policy.phoneFinish)
    }
    var photoBase64 by rememberSaveable(policy.childDeviceId, policy.devicePhotoBase64) {
        mutableStateOf(policy.devicePhotoBase64)
    }
    var isProcessingPhoto by remember { mutableStateOf(false) }
    var photoError by remember { mutableStateOf<String?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isProcessingPhoto = true
                photoError = null
                val encoded = AvatarImageCodec.encodePickedImageToBase64(context, uri)
                if (encoded != null) {
                    photoBase64 = encoded
                } else {
                    photoError = "Could not load selected image."
                }
                isProcessingPhoto = false
            }
        }
    }

    val liveProfile = remember(
        policy.childDeviceId,
        deviceName,
        policy.deviceManufacturer,
        policy.deviceModel,
        productName,
        phoneFinish,
        policy.androidVersion
    ) {
        DeviceHardwareCatalog.resolveProfile(
            childDeviceId = policy.childDeviceId,
            deviceName = deviceName,
            manufacturer = policy.deviceManufacturer,
            model = policy.deviceModel,
            explicitProductName = productName,
            explicitFinish = phoneFinish,
            androidVersion = policy.androidVersion
        )
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SlateCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Customize Device Preview",
                style = MaterialTheme.typography.headlineMedium
            )

            DevicePreviewCard(
                profile = liveProfile,
                devicePhotoBase64 = photoBase64,
                isOnline = device.presence.online,
                batteryLevel = device.presence.batteryLevel,
                isSelected = true,
                showSelectionHighlight = false,
                protectionEnabled = device.policy.protectionEnabled,
                childSetupComplete = device.policy.childSetupComplete
            )

            val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ElectricIndigo,
                unfocusedBorderColor = SlateBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            )

            OutlinedTextField(
                value = deviceName,
                onValueChange = { if (it.length <= 32) deviceName = it },
                label = { Text("Device Display Name (e.g. Ayon's A36)") },
                leadingIcon = { Icon(Icons.Rounded.PhoneAndroid, contentDescription = null) },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = productName,
                onValueChange = { if (it.length <= 36) productName = it },
                label = { Text("Product Name (optional, e.g. Galaxy A36 5G)") },
                placeholder = { Text(liveProfile.productName) },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Phone Thumbnail Color & Photo",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PhoneFinishPalette.entries.forEach { palette ->
                        val active = photoBase64.isBlank() && liveProfile.finishPalette == palette
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    photoBase64 = ""
                                    phoneFinish = palette.id
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) ElectricIndigo.copy(alpha = 0.14f) else com.example.app.ui.theme.MidnightSlate,
                            border = BorderStroke(
                                width = if (active) 1.5.dp else 1.dp,
                                color = if (active) IndigoSoft else SlateBorder
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(Color(palette.backTopHex), Color(palette.screenMidHex))
                                            )
                                        )
                                )
                                Text(
                                    text = palette.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !isProcessingPhoto && !isSaving,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (isProcessingPhoto) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (photoBase64.isBlank()) "Upload Phone Photo" else "Change Phone Photo")
                }

                if (photoBase64.isNotBlank()) {
                    TextButton(
                        onClick = { photoBase64 = "" },
                        enabled = !isSaving
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = CrimsonAlert,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Use Auto", color = CrimsonAlert)
                    }
                }
            }

            val inlineError = photoError ?: errorMessage
            if (!inlineError.isNullOrBlank()) {
                Text(
                    text = inlineError,
                    style = MaterialTheme.typography.bodySmall,
                    color = CrimsonAlert
                )
            }

            Button(
                onClick = {
                    onSave(
                        policy.childDeviceId,
                        deviceName.trim(),
                        productName.trim(),
                        phoneFinish,
                        photoBase64
                    )
                },
                enabled = !isSaving && !isProcessingPhoto,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo, contentColor = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("Save Device Preview", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
