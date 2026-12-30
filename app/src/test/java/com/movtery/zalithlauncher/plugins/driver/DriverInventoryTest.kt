package com.movtery.zalithlauncher.plugins.driver

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class DriverInventoryTest {
    @Test fun validatesElfArchitectureBeforeListingThirdPartyDrivers(){
        val file=File.createTempFile("vulkan-fixture",".so")
        try {
            val header=ByteArray(64)
            header[0]=0x7f;header[1]=69;header[2]=76;header[3]=70
            header[4]=2;header[5]=1;header[16]=3;header[18]=183.toByte()
            file.writeBytes(header);assertTrue(DriverPluginManager.arm64Library(file))
            header[18]=62;file.writeBytes(header);assertFalse(DriverPluginManager.arm64Library(file))
            header[18]=183.toByte();header[4]=1;file.writeBytes(header);assertFalse(DriverPluginManager.arm64Library(file))
            file.writeBytes(ByteArray(2));assertFalse(DriverPluginManager.arm64Library(file))
        }finally{file.delete()}
    }
}
