package com.example.musamer.data.remote

import android.content.Context
import com.example.musamer.domain.repository.AuthRepository
import com.example.musamer.domain.repository.CloudLibraryProvider

/** The app's sole provider-selection point for signed-in cloud rooms and PDF files. */
object CloudLibraryProviderFactory {
    fun create(
        context: Context,
        workerUrl: String,
        authRepository: AuthRepository
    ): CloudLibraryProvider? {
        val normalizedUrl = workerUrl.trim().trimEnd('/')
        if (!normalizedUrl.startsWith("https://")) return null
        return CloudflareWorkerLibraryProvider(
            context = context,
            workerUrl = normalizedUrl,
            accessToken = { authRepository.currentAccessToken() }
        )
    }
}
