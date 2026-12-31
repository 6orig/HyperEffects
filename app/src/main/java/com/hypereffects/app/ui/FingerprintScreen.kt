package com.hypereffects.app.ui

import androidx.compose.runtime.Composable

/**
 * The Finger print tab. The animation itself isn't in this build yet: it needs the Lottie
 * file, which is loaded from assets/fingerprint.json once it's added.
 */
@Composable
fun FingerprintScreen() {
    PageList("Finger print", "Covers the fingerprint icon with an animation") {
        item(key = "status") {
            Group("Status") {
                InfoRow(
                    "Animation not added yet",
                    "Send the Lottie .json file of the animation, and it will play here.",
                )
            }
        }
    }
}
