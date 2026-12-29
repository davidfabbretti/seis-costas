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
) {
    companion object {
        fun fromEnv(env: Map<String, String>): Config {
            fun ms(name: String, default: Long) = env[name]?.takeIf { it.isNotBlank() }?.toLong()?.also { require(it >= 0) { "$name inválido" } } ?: default
            val port = ms("PORT", 8080).toInt()
            return Config(
                port = port,
                publicUrl = (env["PUBLIC_URL"]?.takeIf { it.isNotBlank() } ?: "http://localhost:$port").trimEnd('/')
                    .also { require(it.startsWith("http://") || it.startsWith("https://")) { "PUBLIC_URL debe empezar con http:// o https://" } },
                pairingCode = env["TV_PAIRING_CODE"]?.takeIf { it.isNotBlank() } ?: Secrets.code(6),
                dataDir = Path.of(env["DATA_DIR"]?.takeIf { it.isNotBlank() } ?: "data"),
                disconnectMs = ms("DISCONNECT_MS", 60_000), discardMs = ms("DISCARD_MS", 90_000),
                offerMs = ms("OFFER_MS", 20_000), botDelayMs = ms("BOT_DELAY_MS", 900),
            )
        }
    }
}
