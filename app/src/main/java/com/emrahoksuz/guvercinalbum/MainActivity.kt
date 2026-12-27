package com.emrahoksuz.guvercinalbum
import android.app.Activity
import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.ValueCallback
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.webkit.ConsoleMessage
import android.widget.Toast

class MainActivity:Activity(){
 private lateinit var web:WebView
 private var callback:ValueCallback<Array<Uri>>?=null
 private val fileRequestCode=4103
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  web=WebView(this)
  web.settings.javaScriptEnabled=true
  web.settings.domStorageEnabled=true
  web.settings.databaseEnabled=true
  web.settings.allowFileAccess=true
  web.settings.allowContentAccess=true
  web.settings.javaScriptCanOpenWindowsAutomatically=true
  web.webViewClient=WebViewClient()
  web.webChromeClient=object:WebChromeClient(){
   override fun onConsoleMessage(message:ConsoleMessage):Boolean{
    Log.d("GuvercinAlbumWeb", "${message.message()} -- line ${message.lineNumber()}")
    return true
   }
   override fun onShowFileChooser(w:WebView?,c:ValueCallback<Array<Uri>>?,p:FileChooserParams?):Boolean{
    callback?.onReceiveValue(null)
    callback=c
    return try{
     val types=(p?.acceptTypes?: emptyArray()).filter{it.isNotBlank() && it!="*/*"}.distinct().toTypedArray()
     val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
      addCategory(Intent.CATEGORY_OPENABLE)
      type=if(types.size==1)types[0] else "*/*"
      if(types.size>1)putExtra(Intent.EXTRA_MIME_TYPES,types)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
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
  val page=assets.open("index.html").bufferedReader(Charsets.UTF_8).use{it.readText()}
  web.loadDataWithBaseURL("https://appassets.androidplatform.net/assets/",page,"text/html","UTF-8",null)
 }
 @Deprecated("Deprecated")
 override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
  super.onActivityResult(requestCode,resultCode,data)
  if(requestCode==fileRequestCode){
   val result=if(resultCode==RESULT_OK&&data?.data!=null)arrayOf(data.data!!) else null
   callback?.onReceiveValue(result);callback=null
  }
 }
 override fun onBackPressed(){
  if(::web.isInitialized&&web.canGoBack())web.goBack() else super.onBackPressed()
 }
}