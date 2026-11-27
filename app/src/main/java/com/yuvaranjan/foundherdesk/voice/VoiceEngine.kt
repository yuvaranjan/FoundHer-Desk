package com.yuvaranjan.foundherdesk.voice

import com.yuvaranjan.foundherdesk.data.AppLanguage

interface VoiceEngine {
    fun startListening()
    fun stopListening()
    fun speak(text: String, language: AppLanguage)
    fun stopSpeaking()
    fun close()
}
