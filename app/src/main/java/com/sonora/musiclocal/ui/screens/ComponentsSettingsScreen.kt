package com.sonora.musiclocal.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sonora.contract.SonoraSystemCompatibilityReport
import com.sonora.contract.SonoraSystemContract
import com.sonora.contract.SonoraSystemStatus
import com.sonora.musiclocal.R
import com.sonora.musiclocal.system.AddSystemSonoraReport
import com.sonora.musiclocal.system.AddSystemSonoraStatus
import com.sonora.musiclocal.system.SonoraSystemManager

/**
 * Sección Configuración → Componentes → Sonora System.
 * Incluye el componente integrado **Add System Sonora** para localizar, verificar
 * e instalar `assets/Assistant Sonora/SonoraSystem.apk` mediante el instalador oficial de Android.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComponentsSettingsScreen(
  report: SonoraSystemCompatibilityReport,
  bundledApkReport: AddSystemSonoraReport,
  isChecking: Boolean,
  statusNotice: String?,
  isVideoPlaybackActive: Boolean,
  onCheckStatus: () -> Unit,
  onInstallOrUpdate: () -> Unit,
  onRequestInstallPermission: () -> Unit,
  onUninstall: () -> Unit,
  onOpenSystemVideoLibrary: () -> Unit,
  onBack: () -> Unit,
) {
  BackHandler { onBack() }

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(
              text = stringResource(R.string.components_settings_title),
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = stringResource(R.string.sonora_system_title),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("components_back_btn"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = "Volver",
            )
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background,
        ),
      )
    },
  ) { innerPadding ->
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .padding(innerPadding)
          .navigationBarsPadding()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      if (!statusNotice.isNullOrBlank()) {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.secondaryContainer,
          modifier = Modifier.fillMaxWidth().testTag("components_status_notice"),
        ) {
          Text(
            text = statusNotice,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(12.dp),
          )
        }
      }

      // Tarjeta de estado del componente instalado Sonora System
      Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().testTag("sonora_system_status_card"),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Rounded.Extension,
              contentDescription = null,
              tint =
                if (report.canEnableVideoFeatures) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(32.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stringResource(R.string.sonora_system_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = stringResource(R.string.sonora_system_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          val badgeColor =
            when (report.status) {
              SonoraSystemStatus.INSTALLED_COMPATIBLE -> MaterialTheme.colorScheme.primaryContainer
              SonoraSystemStatus.UPDATE_AVAILABLE -> MaterialTheme.colorScheme.tertiaryContainer
              SonoraSystemStatus.NOT_INSTALLED -> MaterialTheme.colorScheme.surfaceContainerHigh
              else -> MaterialTheme.colorScheme.errorContainer
            }
          val badgeContentColor =
            when (report.status) {
              SonoraSystemStatus.INSTALLED_COMPATIBLE -> MaterialTheme.colorScheme.onPrimaryContainer
              SonoraSystemStatus.UPDATE_AVAILABLE -> MaterialTheme.colorScheme.onTertiaryContainer
              SonoraSystemStatus.NOT_INSTALLED -> MaterialTheme.colorScheme.onSurfaceVariant
              else -> MaterialTheme.colorScheme.onErrorContainer
            }
          val badgeIcon =
            when {
              report.canEnableVideoFeatures -> Icons.Rounded.CheckCircle
              report.isInstalled -> Icons.Rounded.Warning
              else -> Icons.Rounded.Extension
            }

          Surface(
            shape = RoundedCornerShape(12.dp),
            color = badgeColor,
            modifier = Modifier.fillMaxWidth().testTag("sonora_system_status_badge"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = badgeIcon,
                contentDescription = null,
                tint = badgeContentColor,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = SonoraSystemManager.statusBadgeLabel(report.status),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = badgeContentColor,
              )
            }
          }

          Text(
            text = report.userMessage,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          MetadataRow("Paquete", SonoraSystemContract.SYSTEM_PACKAGE_NAME)
          MetadataRow(
            "Versión instalada",
            if (report.isInstalled) {
              "${report.installedVersionName ?: "—"} (${report.installedVersionCode ?: 0})"
            } else {
              "No instalado"
            },
          )
          MetadataRow(
            "Protocolo IPC",
            if (report.installedProtocolVersion != null) {
              "v${report.installedProtocolVersion} (esperado v${SonoraSystemContract.PROTOCOL_VERSION})"
            } else {
              "Esperado v${SonoraSystemContract.PROTOCOL_VERSION}"
            },
          )
          MetadataRow(
            "Verificación de firma",
            when {
              !report.isInstalled -> "Pendiente de instalación"
              report.isSignatureValid -> "Verificada"
              else -> "No coincide"
            },
          )
          if (report.canEnableVideoFeatures && isVideoPlaybackActive) {
            MetadataRow("Sesión de vídeo", "Activa y sincronizada")
          }
        }
      }

      // Tarjeta obligatoria **Add System Sonora** (APK integrado en assets/Assistant Sonora/SonoraSystem.apk)
      Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth().testTag("add_system_sonora_card"),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Rounded.Folder,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "Add System Sonora",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }

          val apkStatusLabel =
            stringResource(
              if (bundledApkReport.assetExists) R.string.sonora_system_apk_found
              else R.string.sonora_system_apk_not_found
            )
          val apkStatusContainerColor =
            when {
              !bundledApkReport.assetExists -> MaterialTheme.colorScheme.surfaceContainerHigh
              bundledApkReport.status == AddSystemSonoraStatus.INVALID_OR_CORRUPT_APK ||
                bundledApkReport.status == AddSystemSonoraStatus.WRONG_PACKAGE ||
                bundledApkReport.status == AddSystemSonoraStatus.SIGNATURE_MISMATCH ||
                bundledApkReport.status == AddSystemSonoraStatus.INCOMPATIBLE_VERSION ||
                bundledApkReport.status == AddSystemSonoraStatus.INSUFFICIENT_SPACE ->
                MaterialTheme.colorScheme.errorContainer
              else -> MaterialTheme.colorScheme.primaryContainer
            }
          val apkStatusContentColor =
            when {
              !bundledApkReport.assetExists -> MaterialTheme.colorScheme.onSurfaceVariant
              bundledApkReport.status == AddSystemSonoraStatus.INVALID_OR_CORRUPT_APK ||
                bundledApkReport.status == AddSystemSonoraStatus.WRONG_PACKAGE ||
                bundledApkReport.status == AddSystemSonoraStatus.SIGNATURE_MISMATCH ||
                bundledApkReport.status == AddSystemSonoraStatus.INCOMPATIBLE_VERSION ||
                bundledApkReport.status == AddSystemSonoraStatus.INSUFFICIENT_SPACE ->
                MaterialTheme.colorScheme.onErrorContainer
              else -> MaterialTheme.colorScheme.onPrimaryContainer
            }

          Surface(
            shape = RoundedCornerShape(12.dp),
            color = apkStatusContainerColor,
            modifier = Modifier.fillMaxWidth().testTag("add_system_sonora_apk_status"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector =
                  if (bundledApkReport.assetExists) Icons.Rounded.CheckCircle
                  else Icons.Rounded.Warning,
                contentDescription = null,
                tint = apkStatusContentColor,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = apkStatusLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = apkStatusContentColor,
              )
            }
          }

          Text(
            text = bundledApkReport.userMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("add_system_sonora_message"),
          )

          MetadataRow("Ruta integrada", "assets/${bundledApkReport.assetPath}")
          MetadataRow("Estado del APK", apkStatusLabel)
          if (bundledApkReport.bundledVersionName != null || bundledApkReport.bundledVersionCode != null) {
            MetadataRow(
              "Versión integrada",
              "${bundledApkReport.bundledVersionName ?: "—"} (${bundledApkReport.bundledVersionCode ?: 0})",
            )
          }
          if (!bundledApkReport.sha256Hex.isNullOrBlank()) {
            MetadataRow("Integridad SHA-256", "${bundledApkReport.sha256Hex.take(12)}…")
          }

          if (bundledApkReport.status == AddSystemSonoraStatus.INSTALL_PERMISSION_REQUIRED) {
            Button(
              onClick = onRequestInstallPermission,
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .testTag("sonora_system_permission_btn"),
              shape = RoundedCornerShape(14.dp),
            ) {
              Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text(stringResource(R.string.sonora_system_allow_install_source))
            }
          }

          if (bundledApkReport.status == AddSystemSonoraStatus.UPDATE_AVAILABLE &&
            bundledApkReport.canLaunchInstaller
          ) {
            Button(
              onClick = onInstallOrUpdate,
              enabled = !isChecking,
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .testTag("sonora_system_update_btn"),
              shape = RoundedCornerShape(14.dp),
            ) {
              Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text(stringResource(R.string.sonora_system_update))
            }
          } else if (!report.isInstalled) {
            val canInstallNow =
              bundledApkReport.assetExists &&
                bundledApkReport.canLaunchInstaller &&
                bundledApkReport.status != AddSystemSonoraStatus.INSTALL_PERMISSION_REQUIRED &&
                !isChecking
            Button(
              onClick = onInstallOrUpdate,
              enabled = canInstallNow,
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .testTag("sonora_system_install_btn"),
              shape = RoundedCornerShape(14.dp),
            ) {
              Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text(stringResource(R.string.sonora_system_install))
            }
          }
        }
      }

      if (report.isInstalled) {
        if (report.canEnableVideoFeatures) {
          FilledTonalButton(
            onClick = onOpenSystemVideoLibrary,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
              .testTag("sonora_system_open_videos_btn"),
            shape = RoundedCornerShape(14.dp),
          ) {
            Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.sonora_system_open_videos))
          }
        }

        OutlinedButton(
          onClick = onUninstall,
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .testTag("sonora_system_uninstall_btn"),
          shape = RoundedCornerShape(14.dp),
        ) {
          Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text(stringResource(R.string.sonora_system_uninstall))
        }
      }

      OutlinedButton(
        onClick = onCheckStatus,
        enabled = !isChecking,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
          .testTag("sonora_system_check_btn"),
        shape = RoundedCornerShape(14.dp),
      ) {
        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          if (isChecking) "Comprobando..." else stringResource(R.string.sonora_system_check_updates)
        )
      }

      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.padding(14.dp),
          verticalAlignment = Alignment.Top,
        ) {
          Icon(
            imageVector = Icons.Rounded.Security,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Text(
            text = "Sonora System es un componente auxiliar opcional dependiente funcionalmente de Sonora. " +
              "Add System Sonora verifica integridad SHA-256, paquete y firma antes de entregar el APK por FileProvider (content://) al instalador oficial de Android.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      Spacer(modifier = Modifier.height(8.dp))
    }
  }
}

@Composable
private fun MetadataRow(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.bodySmall,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}
