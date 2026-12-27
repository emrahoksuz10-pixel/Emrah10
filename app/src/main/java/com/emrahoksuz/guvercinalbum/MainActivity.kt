package com.emrahoksuz.guvercinalbum
import android.app.Activity
import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.ValueCallback
import android.content.Intent
import android.net.Uri
import android.widget.Toast
class MainActivity:Activity(){
 private lateinit var web:WebView
 private var callback:ValueCallback<Array<Uri>>?=null
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState)
  web=WebView(this);web.settings.javaScriptEnabled=true;web.settings.domStorageEnabled=true;web.settings.allowFileAccess=true;web.settings.allowContentAccess=true
  web.webViewClient=WebViewClient()
  web.webChromeClient=object:WebChromeClient(){override fun onShowFileChooser(w:WebView?,c:ValueCallback<Array<Uri>>?,p:FileChooserParams?):Boolean{
   callback?.onReceiveValue(null);callback=c
   return try{val i=Intent(Intent.ACTION_GET_CONTENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type=when{p?.acceptTypes?.any{it.startsWith("video/")}==true->"video/*";p?.acceptTypes?.any{it.startsWith("image/")}==true->"image/*";else->"*/*"}}
    startActivityForResult(i,4103);true
   }catch(e:Exception){callback?.onReceiveValue(null);callback=null;Toast.makeText(this@MainActivity,"Dosya seçici açılamadı.",Toast.LENGTH_LONG).show();false}
  }}
  setContentView(web);web.loadUrl("file:///android_asset/index.html")
 }
 @Deprecated("Deprecated")
 override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){super.onActivityResult(requestCode,resultCode,data);if(requestCode==4103){val r=if(resultCode==RESULT_OK&&data?.data!=null)arrayOf(data.data!!) else null;callback?.onReceiveValue(r);callback=null}}
 override fun onBackPressed(){if(::web.isInitialized&&web.canGoBack())web.goBack() else super.onBackPressed()}
}