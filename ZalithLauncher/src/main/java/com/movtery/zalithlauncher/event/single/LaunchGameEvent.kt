package com.movtery.zalithlauncher.event.single

/** An optional, one-off server target. Never persisted in instance settings. */
class LaunchGameEvent @JvmOverloads constructor(val serverAddress:String?=null,val instancePath:String?=null)
