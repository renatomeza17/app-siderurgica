package pe.edu.unmsm.siderurgica

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import pe.edu.unmsm.siderurgica.di.appModule

class SiderurgicaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin { androidContext(this@SiderurgicaApp); modules(appModule) }
        installAppCheck()
    }

    /**
     * HU13 · Firebase AI Logic valida un token de App Check en cada llamada a Gemini.
     * - Debug (Android Studio / emulador): imprime en Logcat un "debug secret" que se registra en la consola.
     * - Release (Play Store): Play Integrity, requiere registrar la huella SHA-256 en Firebase.
     */
    private fun installAppCheck() {
        val app = FirebaseApp.getApps(this).firstOrNull() ?: return
        FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(
            if (BuildConfig.DEBUG) DebugAppCheckProviderFactory.getInstance()
            else PlayIntegrityAppCheckProviderFactory.getInstance())
    }
}
