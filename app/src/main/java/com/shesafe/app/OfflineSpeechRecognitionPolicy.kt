package com.shesafe.app

/** Policy for strictly on-device speech recognition. */
object OfflineSpeechRecognitionPolicy {
    const val MIN_API = 31

    fun isApiSupported(apiLevel: Int): Boolean = apiLevel >= MIN_API

    fun canStart(apiLevel: Int, hasMicrophonePermission: Boolean, onDeviceRecognizerAvailable: Boolean): Boolean =
        isApiSupported(apiLevel) && hasMicrophonePermission && onDeviceRecognizerAvailable
}
