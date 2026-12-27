package com.movtery.zalithlauncher.launch

import org.junit.Assert.*
import org.junit.Test

class VersionMetadataRoutingTest {
    @Test fun customOrLoaderManifestCannotBeOverwrittenByCoincidentallyNamedOfficialVersion(){
        assertFalse(VersionMetadataRouting.useListed(true,"1.21.1","1.20.1",null))
        assertFalse(VersionMetadataRouting.useListed(true,"1.21.1","fabric-loader-0.15.11-1.21.1","1.21.1"))
        assertFalse(VersionMetadataRouting.useListed(true,"1.21.1",null,null))
        assertTrue(VersionMetadataRouting.useListed(true,"1.21.1","1.21.1",null))
        assertTrue(VersionMetadataRouting.useListed(false,"1.21.1",null,null))
    }
}
