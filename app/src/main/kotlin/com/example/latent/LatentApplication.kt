package com.example.latent

import android.app.Application
import com.example.latent.data.LatentRepository

class LatentApplication : Application() {
    lateinit var repository: LatentRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = LatentRepository(this)
    }
}
