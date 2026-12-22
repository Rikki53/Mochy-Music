package com.riki.chordwave.di

import com.riki.chordwave.backup.CloudBackupManager
import com.riki.chordwave.backup.CloudSignIn
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** for the cloud login callback and the scheduled backup worker, which hilt doesn't build */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface CloudBackupEntryPoint {
    fun cloudSignIn(): CloudSignIn

    fun cloudBackupManager(): CloudBackupManager

    fun phoneLinkHost(): com.riki.chordwave.link.phone.PhoneLinkHost
}
