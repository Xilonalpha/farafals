package com.synthesis.engine.xilon

import java.io.DataInputStream
import java.io.File

fun main(args:Array<String>){
    val sector=args.single().toInt()
    val product=when(sector){
        2 -> "tess2018234235059-s0002-0000000388104525-0121-s_lc.fits"
        4 -> "tess2018292075959-s0004-0000000388104525-0124-s_lc.fits"
        else -> error("unregistered sector")
    }
    val uri=checkNotNull(tessPairedTargetPixelUri("388104525",sector,"mast:TESS/product/"+product))
    val file=File(uri.substringAfterLast('/'))
    val result=DataInputStream(file.inputStream().buffered()).use { input ->
        // The local A winner in the archived classifier, no catalogue timing fit.
        TessPixelAudit.read(input,"388104525",sector,1354.9008612126481,2.5010219308814445,2.3447080602013544){}
    }
    println("FIXED_PIXEL "+sector+" "+result)
}
