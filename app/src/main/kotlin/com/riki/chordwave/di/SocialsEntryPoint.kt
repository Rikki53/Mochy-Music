package com.riki.chordwave.di

import com.riki.chordwave.eq.AudioFxService
import com.riki.chordwave.eq.AudioLabStore
import com.riki.chordwave.social.SharedPlaylists
import com.riki.chordwave.social.Socials
import com.riki.chordwave.together.Together
import com.riki.chordwave.together.TogetherServers
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

// for menus and sheets that aren't tied to a view model, like show in profile or listen together sheets
@EntryPoint
@InstallIn(SingletonComponent::class)
interface SocialsEntryPoint {
    fun socials(): Socials

    fun sharedPlaylists(): SharedPlaylists

    fun together(): Together

    fun togetherServers(): TogetherServers

    fun audioLab(): AudioLabStore

    fun audioFx(): AudioFxService
}
