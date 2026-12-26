package com.agentchat.core

import java.io.File

/**
 * Защита от опасных команд. Работает ВСЕГДА (особенно при root) и не отключается ИИ.
 * Пользователь может видеть список в настройках.
 */
object Safety {
    data class Rule(val title: String, val regex: Regex)

    val rules: List<Rule> = listOf(
        Rule("Удаление корня / системных папок", Regex("""\brm\s+(-[a-zA-Z]*\s+)*(--no-preserve-root\s+)?(/|/\*|/system\S*|/vendor\S*|/data|/data/\*|/sdcard/?\*?|/storage\S*|/etc\S*|/bin\S*|/sbin\S*|/boot\S*|/proc\S*|/dev\S*|~/?|${'$'}HOME/?)(\s|$)""")),
        Rule("rm --no-preserve-root", Regex("""--no-preserve-root""")),
        Rule("Форматирование / запись в блочные устройства", Regex("""\b(mkfs(\.\w+)?|fdisk|parted|wipefs|format)\b|\bdd\b.*\bof=/dev/""")),
        Rule("Запись в /dev/block", Regex(""">\s*/dev/(block|sd\w|mmcblk\w*|sda)""")),
        Rule("Fork-бомба", Regex(""":\(\)\s*\{.*\};\s*:""")),
        Rule("Перемонтирование системы", Regex("""\bmount\b.*\b(remount|-o\s+\S*remount)""")),
        Rule("chmod/chown на корень", Regex("""\bch(mod|own)\s+(-[a-zA-Z]+\s+)*\S+\s+(/|/system|/data|/vendor)(\s|$)""")),
        Rule("Перезагрузка / выключение", Regex("""\b(reboot|poweroff|shutdown|halt)\b|\bsvc\s+power\s+(reboot|shutdown)""")),
        Rule("Сброс / стирание данных", Regex("""\b(pm\s+clear|wipe\s+data|factory_?reset|fastboot|flash_image|dd\s+if=/dev/(zero|urandom))""")),
        Rule("Установка/удаление системных пакетов", Regex("""\bpm\s+(uninstall|disable)\s+(com\.android|android|com\.google)""")),
        Rule("Опасный pipe в shell (curl | sh)", Regex("""\b(curl|wget)\b[^|;]*\|\s*(su\s+-c\s+)?(ba|z)?sh\b""")),
        Rule("Удаление всего в текущей папке через root", Regex("""\bsu\b.*\brm\s+-[a-zA-Z]*r[a-zA-Z]*f?\s+\*""")),
    )

    fun check(cmd: String): String? {
        val normalized = cmd.replace("\\\n", " ").replace(Regex("""\s+"""), " ")
        for (r in rules) if (r.regex.containsMatchIn(normalized)) return r.title
        return null
    }

    /** Файловые инструменты работают только внутри выбранной корневой папки. */
    fun resolveInside(root: String, path: String): File? {
        val rootFile = File(root).canonicalFile
        val f = (if (path.startsWith("/")) File(path) else File(rootFile, path)).canonicalFile
        return if (f.path == rootFile.path || f.path.startsWith(rootFile.path + File.separator)) f else null
    }
}
