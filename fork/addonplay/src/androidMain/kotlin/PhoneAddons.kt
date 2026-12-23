package org.simpmusic.fork.addonplay

import android.content.Context
import org.simpmusic.fork.addons.check.Decoders
import org.simpmusic.fork.sources.account.androidSecretCipher

/** The key never leaves Android's keystore, and the folder is left out of device backups. */
fun phoneAddons(context: Context): AddonSystem = AddonSystem(context.noBackupFilesDir, androidSecretCipher(), Decoders.STEREO_ONLY)
