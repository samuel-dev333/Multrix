package com.samuelDev.Multrix

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import java.io.File

private data class EditorModule(
  val title: String,
  val description: String,
  val mimeTypes: Array<String>
)

class MainActivity : ComponentActivity() {
  companion object {
    init { System.loadLibrary("multrix") }
    private val folderNames = listOf("Multrix Vídeo", "Multrix Fotos", "Multrix Áudio")
    private const val PREFS = "multrix_storage"
    private const val PREF_DESTINATION = "destination"
    private const val PREF_SD_TREE = "sd_tree_uri"
  }

  private val status = mutableStateOf("Selecione um módulo para começar.")
  private val hasBroadStorageAccess = mutableStateOf(false)
  private val destination = mutableStateOf("internal")
  private val selectedModule = mutableStateOf("Início")
  private val selectedFile = mutableStateOf("Nenhum arquivo selecionado.")
  private val history = mutableStateListOf<String>()

  private val modules = listOf(
    EditorModule("Imagens", "Editor de fotos e documentos em camadas. Ferramentas de edição serão ativadas conforme os motores forem implementados.", arrayOf("image/*")),
    EditorModule("Áudio", "Estúdio de áudio: seleção de arquivos, cortes, conversão e metadados planejados.", arrayOf("audio/*")),
    EditorModule("Vídeo", "Estúdio de vídeo: importação, reprodução, cortes e exportação planejados.", arrayOf("video/*")),
    EditorModule("Efeitos", "Pré-visualização de filtros e efeitos visuais planejada.", arrayOf("image/*", "video/*")),
    EditorModule("Arquivos", "Área para importar e organizar arquivos de mídia.", arrayOf("*/*"))
  )

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    hasBroadStorageAccess.value = Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()
    val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
    destination.value = prefs.getString(PREF_DESTINATION, "internal") ?: "internal"
    createInternalFolders()

    val treePicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
      if (uri != null) {
        try {
          val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
          contentResolver.takePersistableUriPermission(uri, flags)
          val root = DocumentFile.fromTreeUri(this, uri)
          if (root == null || !root.canWrite()) {
            status.value = "A pasta selecionada não permite gravação."
          } else {
            val missing = folderNames.filter { name ->
              val existing = root.findFile(name)
              existing == null && root.createDirectory(name) == null
            }
            if (missing.isEmpty()) {
              prefs.edit().putString(PREF_SD_TREE, uri.toString())
                .putString(PREF_DESTINATION, "sd").apply()
              destination.value = "sd"
              status.value = "Pastas Multrix criadas/confirmadas no destino selecionado."
            } else {
              status.value = "Não foi possível criar: ${missing.joinToString()}."
            }
          }
        } catch (_: SecurityException) {
          status.value = "O Android não concedeu acesso persistente à pasta selecionada."
        }
      } else {
        status.value = "Seleção de pasta cancelada."
      }
    }

    val filePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri != null) {
        try {
          contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
          // The current read grant remains usable for this activity session.
        }
        val name = queryDisplayName(uri)
        selectedFile.value = name
        history.add(0, "${selectedModule.value}: $name")
        status.value = "Arquivo selecionado. O processamento ainda depende dos motores de mídia."
      } else {
        status.value = "Seleção de arquivo cancelada."
      }
    }

    setContent {
      val currentStatus = status.value
      val broadAccessGranted = hasBroadStorageAccess.value
      val currentDestination = destination.value
      val currentModule = selectedModule.value
      val currentFile = selectedFile.value
      val currentHistory = history.toList()
      MaterialTheme {
        Surface(Modifier.fillMaxSize()) {
          Column(
            Modifier.fillMaxSize().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Text("Multrix", style = MaterialTheme.typography.headlineLarge)
            Text("Central multimídia • Android 7.0+")
            Text("Módulo: $currentModule", style = MaterialTheme.typography.titleMedium)
            modules.forEach { module ->
              OutlinedButton(
                onClick = {
                  selectedModule.value = module.title
                  status.value = "Módulo ${module.title} selecionado."
                },
                modifier = Modifier.fillMaxWidth()
              ) {
                Text("${module.title} — ${module.description}")
              }
            }
            Button(
              onClick = {
                val module = modules.firstOrNull { it.title == selectedModule.value }
                if (module == null) {
                  status.value = "Escolha Imagens, Áudio, Vídeo, Efeitos ou Arquivos primeiro."
                } else {
                  filePicker.launch(module.mimeTypes)
                }
              },
              modifier = Modifier.fillMaxWidth()
            ) { Text("Importar arquivo") }
            Text("Arquivo: $currentFile")
            Text("Acesso amplo ao armazenamento: " + if (broadAccessGranted) "Concedido" else "Não concedido")
            OutlinedButton(onClick = {
              if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                try {
                  startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName")))
                } catch (_: android.content.ActivityNotFoundException) {
                  startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
              } else {
                status.value = "No Android 10 ou anterior, o acesso amplo é gerenciado pelas permissões legadas do sistema."
              }
            }, modifier = Modifier.fillMaxWidth()) {
              Text(if (broadAccessGranted) "Gerenciar acesso amplo" else "Solicitar acesso amplo")
            }
            Text("Destino: " + if (currentDestination == "sd") "Pasta selecionada" else "Armazenamento privado")
            OutlinedButton(onClick = {
              createInternalFolders()
              getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(PREF_DESTINATION, "internal").apply()
              destination.value = "internal"
            }, modifier = Modifier.fillMaxWidth()) {
              Text("Usar armazenamento privado")
            }
            OutlinedButton(onClick = {
              status.value = "Selecione uma pasta no armazenamento ou cartão SD."
              treePicker.launch(null)
            }, modifier = Modifier.fillMaxWidth()) {
              Text("Selecionar pasta de destino")
            }
            Text(currentStatus, style = MaterialTheme.typography.bodyMedium)
            Text("Histórico de arquivos selecionados", style = MaterialTheme.typography.titleMedium)
            if (currentHistory.isEmpty()) {
              Text("O histórico aparecerá aqui.")
            } else {
              currentHistory.take(8).forEach { item -> Text("• $item") }
            }
            Text("Versão 1.2.1 • Edição e conversão ainda em desenvolvimento",
              style = MaterialTheme.typography.labelSmall)
          }
        }
      }
    }
  }

  override fun onResume() {
    super.onResume()
    hasBroadStorageAccess.value = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R || Environment.isExternalStorageManager()
  }

  private fun queryDisplayName(uri: Uri): String {
    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) {
        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (index >= 0) return cursor.getString(index) ?: uri.lastPathSegment ?: "Arquivo"
      }
    }
    return uri.lastPathSegment ?: "Arquivo selecionado"
  }

  private fun createInternalFolders() {
    val root = File(filesDir, "Multrix")
    val allCreated = (root.exists() || root.mkdirs()) && folderNames.all { name ->
      val dir = File(root, name)
      dir.exists() || dir.mkdirs()
    }
    status.value = if (allCreated) {
      "Pastas criadas no armazenamento privado do aplicativo."
    } else {
      "Não foi possível criar as pastas privadas do Multrix."
    }
  }
}
