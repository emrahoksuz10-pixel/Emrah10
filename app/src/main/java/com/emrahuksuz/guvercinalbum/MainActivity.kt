package com.emrahoksuz.guvercinalbum
import android.app.Activity
import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.ValueCallback
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.provider.OpenableColumns
import android.provider.MediaStore
import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.util.Base64
import java.io.IOException
import java.io.File
import java.io.FileOutputStream
import android.widget.Toast

class MainActivity:Activity(){
 private lateinit var web:WebView
 private var callback:ValueCallback<Array<Uri>>?=null
 private val fileRequestCode=4103
 private val backupRequestCode=4104
 private val restoreRequestCode=4105
 private var pendingBackupFile:File?=null
 private var backupOutput:FileOutputStream?=null
 private val backupBuilder=StringBuilder()
 private var mediaDownloadName="guvercin-medya"
 private var mediaDownloadMime="application/octet-stream"
 private var mediaDownloadUri:Uri?=null
 private var mediaDownloadOutput:java.io.OutputStream?=null
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  web=WebView(this)
  web.settings.javaScriptEnabled=true
  web.settings.domStorageEnabled=true
  web.settings.databaseEnabled=true
  web.settings.allowFileAccess=true
  web.settings.allowContentAccess=true
  web.settings.javaScriptCanOpenWindowsAutomatically=true
  web.webViewClient=object:WebViewClient(){
   override fun shouldInterceptRequest(view:WebView?,request:WebResourceRequest?):WebResourceResponse?{
    val url=request?.url ?: return null
    if(url.path=="/assets/cover-custom.webp"){
     return try{
      val bytes=assets.open("cover-custom.webp").use{it.readBytes()}
      WebResourceResponse("image/webp",null,java.io.ByteArrayInputStream(bytes))
     }catch(e:Exception){
      Log.e("GuvercinAlbumWeb","Cover asset load failed",e)
      null
     }
    }
    return null
   }
  }
  web.addJavascriptInterface(BackupBridge(),"AndroidBackup")
  web.webChromeClient=object:WebChromeClient(){
   override fun onConsoleMessage(message:ConsoleMessage):Boolean{
    Log.d("GuvercinAlbumWeb", "${message.message()} -- line ${message.lineNumber()}")
    return true
   }
   override fun onShowFileChooser(w:WebView?,c:ValueCallback<Array<Uri>>?,p:FileChooserParams?):Boolean{
    callback?.onReceiveValue(null)
    callback=c
    return try{
     val types=(p?.acceptTypes?: emptyArray()).mapNotNull{raw->
      val t=raw.trim().lowercase()
      when{
       t=="*.json"||t==".json"->"application/json"
       t.contains("/") && !t.startsWith(".")->t
       else->null
      }
     }.distinct().toTypedArray()
     val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
      addCategory(Intent.CATEGORY_OPENABLE)
      type=if(types.size==1)types[0] else "*/*"
      if(types.size>1)putExtra(Intent.EXTRA_MIME_TYPES,types)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
     }
     startActivityForResult(intent,fileRequestCode)
     true
    }catch(e:Exception){
     callback?.onReceiveValue(null);callback=null
     Toast.makeText(this@MainActivity,"Dosya seçici açılamadı: ${e.message}",Toast.LENGTH_LONG).show()
     false
    }
   }
  }
  setContentView(web)
  // Stable HTTPS origin enables persistent IndexedDB in Android WebView.
  val coverBytes=assets.open("cover-custom.webp").use{it.readBytes()}
  val coverData=Base64.encodeToString(coverBytes,Base64.NO_WRAP)
  val page=assets.open("index.html").bufferedReader(Charsets.UTF_8).use{it.readText()}
   .replace("src=\"cover-custom.webp\"", "src=\"data:image/webp;base64,$coverData\"")
  web.loadDataWithBaseURL("https://appassets.androidplatform.net/assets/",page,"text/html","UTF-8",null)
 }
 @Deprecated("Deprecated")
 override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
  super.onActivityResult(requestCode,resultCode,data)
  if(requestCode==fileRequestCode){
   val result=if(resultCode==RESULT_OK&&data?.data!=null)arrayOf(data.data!!) else null
   if(result!=null){
    try{contentResolver.takePersistableUriPermission(data!!.data!!,Intent.FLAG_GRANT_READ_URI_PERMISSION)}catch(_:Exception){}
   }
   callback?.onReceiveValue(result);callback=null
  }else if(requestCode==restoreRequestCode){
   if(resultCode==RESULT_OK&&data?.data!=null){
    try{
     val input=contentResolver.openInputStream(data.data!!)?:throw IOException("Dosya okunamadı.")
     val declared=outputSize(data.data!!)
     streamRestoreBackup(input,declared)
    }catch(e:Exception){Toast.makeText(this,"Yedek okunamadı: ${e.message}",Toast.LENGTH_LONG).show()}
   }
  }else if(requestCode==backupRequestCode){
   val file=pendingBackupFile
   pendingBackupFile=null
   if(resultCode==RESULT_OK&&data?.data!=null&&file!=null&&file.exists()){
    try{
     if(file.length()==0L)throw IOException("Yedek verisi boş; kaynak dosya 0 bayt.")
     val expected=file.length()
     // Write through a seekable descriptor and sync before closing.
     val pfd=contentResolver.openFileDescriptor(data.data!!,"rwt")
       ?: throw IOException("Seçilen konumda dosya yazma izni açılamadı.")
     pfd.use{descriptor->
      FileOutputStream(descriptor.fileDescriptor).use{output->
       file.inputStream().use{input->
        val copied=input.copyTo(output,64*1024)
        if(copied!=expected)throw IOException("Eksik kopyalama: kaynak "+expected+" bayt, yazılan "+copied+" bayt.")
       }
       output.flush()
       output.fd.sync()
      }
     }
     val verified=contentResolver.openInputStream(data.data!!)?.use{input->
      var total=0L
      val buffer=ByteArray(64*1024)
      while(true){val count=input.read(buffer);if(count<0)break;total+=count}
      total
     } ?: throw IOException("Kaydedilen yedek dosyası yeniden okunamadı.")
     if(verified<=0L||verified!=expected)throw IOException("Yedek doğrulaması başarısız: kaynak "+expected+" bayt, kaydedilen "+verified+" bayt.")
     Toast.makeText(this,"Yedek başarıyla kaydedildi ve doğrulandı ("+verified+" bayt).",Toast.LENGTH_LONG).show()
    }catch(e:Exception){
     Toast.makeText(this,"Yedek kaydedilemedi: "+e.message,Toast.LENGTH_LONG).show()
    }finally{file.delete()}
   }else{
    file?.delete()
    Toast.makeText(this,"Yedek kaydetme iptal edildi.",Toast.LENGTH_SHORT).show()
   }
  }
 }
 private var pendingRestoreInput:java.io.InputStream?=null
 private fun streamRestoreBackup(input:java.io.InputStream,declaredSize:Long){
  pendingRestoreInput=input
  web.evaluateJavascript("window.beginRestoreBackupFromAndroid().then(function(ok){AndroidBackup.onRestoreStarted(!!ok,String(window.restoreError||''));}).catch(function(e){AndroidBackup.onRestoreStarted(false,String(e&&e.message||e));})",null)
 }
 private fun continueRestoreBackup(input:java.io.InputStream){
  val buffer=ByteArray(48*1024)
  fun sendNext(){
   try{
    val count=input.read(buffer)
    if(count<0){
     input.close()
     web.evaluateJavascript("window.finishRestoreBackupFromAndroid().then(function(ok){AndroidBackup.onRestoreFinished(!!ok,String(window.restoreError||''));}).catch(function(e){AndroidBackup.onRestoreFinished(false,String(e&&e.message||e));})",null)
     return
    }
    if(count==0){sendNext();return}
    val chunk=Base64.encodeToString(buffer,0,count,Base64.NO_WRAP)
    web.evaluateJavascript("window.appendRestoreBackupChunk && window.appendRestoreBackupChunk('$chunk')"){accepted->
     if(accepted=="true"){
      pendingRestoreInput=input
      web.evaluateJavascript("window.waitRestoreChunk().then(function(ok){AndroidBackup.onRestoreChunkReady(!!ok,String(window.restoreError||''));}).catch(function(e){AndroidBackup.onRestoreChunkReady(false,String(e&&e.message||e));})",null)
     }else{
      try{input.close()}catch(_:Exception){}
      Toast.makeText(this,"Yedek aktarımı durdu: WebView parçası işleyemedi.",Toast.LENGTH_LONG).show()
     }
    }
   }catch(e:Exception){
    try{input.close()}catch(_:Exception){}
    Toast.makeText(this,"Yedek aktarımı kesildi: ${e.message}",Toast.LENGTH_LONG).show()
   }
  }
  sendNext()
 }
 private fun outputSize(uri:Uri):Long{
  return try{contentResolver.query(uri,arrayOf(OpenableColumns.SIZE),null,null,null)?.use{c->if(c.moveToFirst()&&!c.isNull(0))c.getLong(0) else -1L}?:-1L}catch(_:Exception){-1L}
 }
 private inner class BackupBridge{
  @JavascriptInterface
  fun onRestoreStarted(ok:Boolean,error:String?){
   runOnUiThread{
    val input=pendingRestoreInput
    pendingRestoreInput=null
    if(input==null)return@runOnUiThread
    if(!ok){
     try{input.close()}catch(_:Exception){}
     Toast.makeText(this@MainActivity,"Yedek başlatılamadı: "+(error?.ifBlank{"IndexedDB açılamadı."}?: "IndexedDB açılamadı."),Toast.LENGTH_LONG).show()
    }else continueRestoreBackup(input)
   }
  }
  @JavascriptInterface
  fun onRestoreFinished(ok:Boolean,error:String?){
   runOnUiThread{
    pendingRestoreInput=null
    if(ok)Toast.makeText(this@MainActivity,"Yedek geri yükleme tamamlandı.",Toast.LENGTH_LONG).show()
    else Toast.makeText(this@MainActivity,"Yedek tamamlanamadı: "+(error?.ifBlank{"Dosya doğrulanamadı veya kayıtlar tamamlanamadı."}?: "Dosya doğrulanamadı veya kayıtlar tamamlanamadı.")+". Önceki veri deposu korunmuştur.",Toast.LENGTH_LONG).show()
   }
  }
  @JavascriptInterface
  fun onRestoreChunkReady(ok:Boolean,error:String?){
   runOnUiThread{
    val input=pendingRestoreInput
    pendingRestoreInput=null
    if(input==null)return@runOnUiThread
    if(ok)continueRestoreBackup(input) else{
     try{input.close()}catch(_:Exception){}
     Toast.makeText(this@MainActivity,"Yedek işlenirken hata oluştu: "+(error?.ifBlank{"Bilinmeyen IndexedDB hatası"}?: "Bilinmeyen IndexedDB hatası")+". Mevcut veri deposu korunmuştur.",Toast.LENGTH_LONG).show()
    }
   }
  }
  @JavascriptInterface
  fun chooseBackupFile(){
   runOnUiThread{
    try{
     val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
      addCategory(Intent.CATEGORY_OPENABLE)
      type="application/json"
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
     }
     startActivityForResult(intent,restoreRequestCode)
    }catch(e:Exception){Toast.makeText(this@MainActivity,"Yedek dosyası seçilemedi: ${e.message}",Toast.LENGTH_LONG).show()}
   }
  }

  @JavascriptInterface
  fun beginBackup():Boolean{
   return try{
    synchronized(backupBuilder){
     backupOutput?.close()
     pendingBackupFile?.delete()
     val file=File.createTempFile("guvercin_album_backup_",".json",cacheDir)
     backupOutput=FileOutputStream(file)
     pendingBackupFile=file
     backupBuilder.setLength(0)
    }
    true
   }catch(e:Exception){Log.e("GuvercinAlbumBackup","Backup start failed",e);false}
  }
  @JavascriptInterface
  fun appendBackupChunk(chunk:String?):Boolean{
   return try{
    val safe=chunk?:return false
    if(safe.length>20000)return false
    synchronized(backupBuilder){
     val output=backupOutput?:return false
     output.write(safe.toByteArray(Charsets.UTF_8))
     if(backupBuilder.length<4096)backupBuilder.append(safe.take(4096-backupBuilder.length))
    }
    true
   }catch(t:Throwable){Log.e("GuvercinAlbumBackup","Chunk append failed",t);false}
  }
  @JavascriptInterface
  fun finishBackup():Boolean{
   return try{
    synchronized(backupBuilder){
     backupOutput?.flush()
     backupOutput?.fd?.sync()
     backupOutput?.close()
     backupOutput=null
     val prefix=backupBuilder.toString()
     backupBuilder.setLength(0)
     val current=pendingBackupFile
     if(current==null||!current.exists()||current.length()<80L||!prefix.contains("Emrah_Guvercin_Album"))return false
    }
    runOnUiThread{
     try{
      val intent=Intent(Intent.ACTION_CREATE_DOCUMENT).apply{
       addCategory(Intent.CATEGORY_OPENABLE)
       type="application/json"
       putExtra(Intent.EXTRA_TITLE,"Emrah_Guvercin_Album_Yedek.json")
      }
      startActivityForResult(intent,backupRequestCode)
     }catch(e:Exception){
      pendingBackupFile?.delete()
      pendingBackupFile=null
      Toast.makeText(this@MainActivity,"Dosya kaydetme ekranı açılamadı: "+e.message,Toast.LENGTH_LONG).show()
     }
    }
    true
   }catch(e:Exception){Log.e("GuvercinAlbumBackup","Backup finalization failed",e);false}
  }
  @JavascriptInterface
  fun beginMediaDownload(name:String,mime:String):Boolean{
   return try{
    mediaDownloadOutput?.close()
    mediaDownloadOutput=null
    mediaDownloadUri=null
    mediaDownloadName=name.replace(Regex("[\\\\/:*?\\\"<>|]"),"_").take(120).ifBlank{"guvercin-medya"}
    mediaDownloadMime=mime.ifBlank{"application/octet-stream"}
    val values=ContentValues().apply{
     put(MediaStore.MediaColumns.DISPLAY_NAME,mediaDownloadName)
     put(MediaStore.MediaColumns.MIME_TYPE,mediaDownloadMime)
     if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.Q){
      put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/GuvercinAlbum")
      put(MediaStore.MediaColumns.IS_PENDING,1)
     }
    }
    val uri=contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values)?:return false
    val output=contentResolver.openOutputStream(uri)?:throw IOException("Dosya yazılamadı.")
    mediaDownloadUri=uri
    mediaDownloadOutput=output
    true
   }catch(e:Exception){Log.e("GuvercinAlbumMedia","Download start failed",e);false}
  }
  @JavascriptInterface
  fun appendMediaDownloadChunk(chunk:String):Boolean{
   return try{
    if(chunk.length>70000)return false
    val bytes=Base64.decode(chunk,Base64.DEFAULT)
    synchronized(this){(mediaDownloadOutput?:return false).write(bytes)}
    true
   }catch(e:Exception){Log.e("GuvercinAlbumMedia","Download chunk failed",e);false}
  }
  @JavascriptInterface
  fun finishMediaDownload():Boolean{
   return try{
    val output=synchronized(this){mediaDownloadOutput.also{mediaDownloadOutput=null}}?:return false
    output.flush()
    output.close()
    val uri=mediaDownloadUri?:return false
    if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.Q){
     val done=ContentValues().apply{put(MediaStore.MediaColumns.IS_PENDING,0)}
     contentResolver.update(uri,done,null,null)
    }
    mediaDownloadUri=null
    runOnUiThread{Toast.makeText(this@MainActivity,"Dosya İndirilenler/GüvercinAlbum klasörüne kaydedildi.",Toast.LENGTH_LONG).show()}
    true
   }catch(e:Exception){Log.e("GuvercinAlbumMedia","Download failed",e);runOnUiThread{Toast.makeText(this@MainActivity,"İndirme hatası: ${e.message}",Toast.LENGTH_LONG).show()};false}
  }
 }
 override fun onBackPressed(){
  if(::web.isInitialized&&web.canGoBack())web.goBack() else super.onBackPressed()
 }
}