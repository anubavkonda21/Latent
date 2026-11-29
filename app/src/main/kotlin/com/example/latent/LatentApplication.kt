package com.example.latent

import android.app.Application
import com.example.latent.auth.GoogleAuthManager
import com.example.latent.data.LatentRepository

class LatentApplication : Application() {
    lateinit var authManager: GoogleAuthManager
        private set

    lateinit var repository: LatentRepository
        private set

    override fun onCreate() {
        super.onCreate()
        authManager = GoogleAuthManager()
        repository = LatentRepository(this)
    }
}
