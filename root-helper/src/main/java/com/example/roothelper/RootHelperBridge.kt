package com.example.roothelper

object RootHelperBridge {
    init {
        System.loadLibrary("root_helper")
    }

    external fun execute(requestJson: String): String
}
