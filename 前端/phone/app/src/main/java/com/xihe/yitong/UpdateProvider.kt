package com.xihe.yitong

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/** Grant a read-only URI for a verified APK. No access to databases or other files. */
class UpdateProvider : ContentProvider() {
    override fun onCreate()=true
    private fun resolve(uri:Uri):File{
        val name=uri.pathSegments.singleOrNull()?:throw FileNotFoundException()
        if(!name.matches(Regex("yitong-[0-9]+[.]apk")))throw FileNotFoundException()
        return File(context!!.cacheDir,name)
    }
    override fun openFile(uri:Uri,mode:String):ParcelFileDescriptor {
        if(mode!="r")throw FileNotFoundException()
        return ParcelFileDescriptor.open(resolve(uri),ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun getType(uri:Uri)="application/vnd.android.package-archive"
    override fun query(uri:Uri,projection:Array<out String>?,selection:String?,args:Array<out String>?,order:String?):Cursor{
        val file=resolve(uri)
        val keys=arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE).filter{projection==null||it in projection}
        return MatrixCursor(keys.toTypedArray()).apply{
            val row=newRow()
            for(k in keys)row.add(if(k==OpenableColumns.SIZE)file.length() else file.name)
        }
    }
    override fun insert(uri:Uri,v:ContentValues?):Uri?=throw UnsupportedOperationException()
    override fun delete(uri:Uri,s:String?,args:Array<out String>?):Int=throw UnsupportedOperationException()
    override fun update(uri:Uri,v:ContentValues?,s:String?,args:Array<out String>?):Int=throw UnsupportedOperationException()
}
