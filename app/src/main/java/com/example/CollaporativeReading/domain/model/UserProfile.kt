package com.example.CollaporativeReading.domain.model

data class UserProfile(
    val id: String,
    val email: String,
    val displayName: String,
    val avatarPath: String? = null
)
