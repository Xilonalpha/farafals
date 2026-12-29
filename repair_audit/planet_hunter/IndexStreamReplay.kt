package com.synthesis.engine.xilon

import java.io.File

fun main(args: Array<String>) {
    for (name in args) {
        val file = File(name)
        val sector = file.nameWithoutExtension.toInt()
        val rows = file.reader().use { PlanetHunterPolicy.index(it,sector) }
        for ((tic,product) in rows) println("$sector\t$tic\t${product.filename}")
    }
}
