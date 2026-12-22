package com.riki.chordwave.module.bridge

import com.riki.chordwave.module.LibExpose
import com.riki.chordwave.module.MochyModule
import com.riki.chordwave.module.ModuleFeature
import com.riki.chordwave.module.ModuleHost
import com.riki.chordwave.module.ModuleInfo

class PlaylistPack : MochyModule, LibExpose.Provider {
    override val info = ModuleInfo("example", "Example", "1.0", "Playlist bridge test")
    override val adds = emptySet<ModuleFeature>()
    private lateinit var host: ModuleHost

    override fun attach(host: ModuleHost) {
        this.host = host
    }

    override fun onAppStart() {
        host.log((host as LibExpose.Host).playlists("list"))
    }
}
