package ar.seiscostas.server

import java.nio.file.Path

data class Config(
    val port: Int = 8080,
    /** Dirección que ven la TV y los celulares. Dentro de Docker no se puede deducir. */
    val publicUrl: String,
    val pairingCode: String,
    val dataDir: Path,
    val disconnectMs: Long = 60_000,
    val discardMs: Long = 90_000,
    val offerMs: Long = 20_000,
    val botDelayMs: Long = 900,
    /** Hay un proxy delante que escribe X-Forwarded-For. Sin proxy, cualquiera podría falsear esa cabecera. */
    val trustProxy: Boolean = false,
) {
    companion object {
        fun fromEnv(env: Map<String, String>): Config {
            fun ms(name: String, default: Long) = env[name]?.takeIf { it.isNotBlank() }?.toLong()?.also { require(it >= 0) { "$name inválido" } } ?: default
            val port = ms("PORT", 8080).toInt()
            val url = (env["PUBLIC_URL"]?.takeIf { it.isNotBlank() } ?: "http://localhost:$port").trimEnd('/')
            require(url.startsWith("http://") || url.startsWith("https://")) { "PUBLIC_URL debe empezar con http:// o https://" }
            val given = env["TV_PAIRING_CODE"]?.trim()?.takeIf { it.isNotEmpty() }
            // Con https se asume que el servidor está en internet y cualquiera puede probar códigos.
            require(url.startsWith("http://") || (given?.length ?: 0) >= 10) { "Con https, TV_PAIRING_CODE debe tener al menos 10 caracteres" }
            val code = given ?: Secrets.code(6)
            return Config(
                port = port,
                publicUrl = url,
                pairingCode = code,
                dataDir = Path.of(env["DATA_DIR"]?.takeIf { it.isNotBlank() } ?: "data"),
                disconnectMs = ms("DISCONNECT_MS", 60_000), discardMs = ms("DISCARD_MS", 90_000),
                offerMs = ms("OFFER_MS", 20_000), botDelayMs = ms("BOT_DELAY_MS", 900),
                trustProxy = env["TRUST_PROXY"].toBoolean(),
            )
        }
    }
}
