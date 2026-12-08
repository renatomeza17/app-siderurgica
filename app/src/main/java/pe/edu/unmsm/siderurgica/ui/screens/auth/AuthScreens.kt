package pe.edu.unmsm.siderurgica.ui.screens.auth

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import pe.edu.unmsm.siderurgica.ui.common.*

/** Estructura común de las pantallas de acceso: marca arriba y formulario en una tarjeta. */
@Composable private fun AuthLayout(title: String, subtitle: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        BrandBanner()
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp, shadowElevation = 1.dp) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = MaterialTheme.typography.headlineSmall)
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                content()
            }
        }
    }
}

@Composable private fun EmailField(value: String, onChange: (String) -> Unit, enabled: Boolean) {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text("Correo electrónico") }, singleLine = true,
        enabled = enabled, shape = MaterialTheme.shapes.medium, leadingIcon = { Icon(Icons.Default.Email, null) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
}

@Composable fun LoginScreen(onRegister: () -> Unit, vm: LoginViewModel = koinViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var email by rememberSaveable { mutableStateOf("") }
    // Credentials are ephemeral; do not persist passwords in saved state or Firestore.
    var password by remember { mutableStateOf("") }
    AuthLayout("Bienvenido de nuevo", "Ingresa para continuar con tu operación.") {
        EmailField(email, { email = it }, !state.busy)
        PasswordField(password, { password = it }, enabled = !state.busy)
        TextButton(onClick = { vm.resetPassword(email) }, enabled = !state.busy, modifier = Modifier.align(Alignment.End)) { Text("¿Olvidaste tu contraseña?") }
        BusyBar(state.busy)
        Notice(state.message)
        Button(onClick = { vm.submit(email, password) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Ingresar") }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text("¿No tienes cuenta?", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { vm.clear(); onRegister() }, enabled = !state.busy) { Text("Crear cuenta") }
        }
    }
}

@Composable fun RegisterScreen(onBack: () -> Unit, vm: RegisterViewModel = koinViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    AuthLayout("Crea tu acceso", "Verifica tu correo después del registro. El administrador asignará tu acceso empresarial.") {
        EmailField(email, { email = it }, !state.busy)
        PasswordField(password, { password = it }, enabled = !state.busy)
        PasswordField(confirmation, { confirmation = it }, "Repetir contraseña", !state.busy)
        BusyBar(state.busy)
        Notice(state.message)
        Button(onClick = { vm.submit(email, password, confirmation) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Registrar") }
        TextButton(onClick = onBack, enabled = !state.busy, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Ya tengo cuenta · Volver al ingreso") }
    }
}

@Composable fun VerificationScreen(state: SessionState, vm: SessionViewModel) {
    AuthLayout("Verifica tu correo", "Enviamos el enlace a ${state.account?.email.orEmpty()}.") {
        Text("Abre el enlace de Firebase y vuelve aquí. Si tu cuenta ya existía, también necesita correo verificado para acceder a los datos.",
            style = MaterialTheme.typography.bodyMedium)
        Notice(state.message)
        BusyBar(state.busy)
        Button(onClick = vm::refresh, enabled = !state.busy, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Ya verifiqué mi correo") }
        OutlinedButton(onClick = vm::resendVerification, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Reenviar enlace") }
        TextButton(onClick = vm::logout, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Cerrar sesión", textAlign = TextAlign.Center)
        }
    }
}
