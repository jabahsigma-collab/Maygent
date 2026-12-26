# AgentChat — Android-агент с мозгом Maygent

Android-приложение (Kotlin + Jetpack Compose + Chaquopy Python) для общения
с любой OpenAI-совместимой моделью. Внутри приложения упакован **полный
Python-агент Maygent** (Hermes-style): память, скиллы, субагенты, A2A, MCP,
cron, плагины, эмбеддинги, траектории и веб-интерфейс.

## Сборка (GitHub Actions)

Залей репозиторий в GitHub — Actions соберёт два APK:
`AgentChat-32bit` (armeabi-v7a) и `AgentChat-64bit` (arm64-v8a).
Workflows:
- `.github/workflows/build.yml` — корень репозитория (собирает `Android/AgentChat`)
- `Android/AgentChat/.github/workflows/build.yml` — если пушишь только папку приложения

Локально: `gradle assembleArm64Release` / `gradle assembleArm32Release`
(JDK 17, Android SDK, Python 3.11 для Chaquopy).

## Первый запуск

Настройки → Модели → «Добавить модель»: название, ссылка API, ключ →
«Загрузить модели» → выбрать.

## Запуск мозга Maygent (Python)

Все коды Maygent лежат в `app/src/main/python/` (core/, interfaces/,
plugins/, run.py, maygent_bridge.py). В приложении открой инструмент
«Python» и выполни:

```python
import maygent_bridge as mb

# подключить свой провайдер (URL + ключ + модель)
mb.setup(base_url='https://api.openai.com/v1', api_key='sk-...', model='gpt-4o-mini')

# поговорить с агентом (память, инструменты, самообучение — всё работает)
print(mb.chat('Привет! Запомни, что меня зовут Алишер.'))
print(mb.chat('Как меня зовут?'))
print(mb.memory())      # факты памяти
print(mb.skills())      # скиллы
print(mb.status())      # токены и статистика
```

Или запустить консольный чат: `import run` — файлы и настройки хранятся
в папке приложения (`MAYGENT_HOME`), APK остаётся только для чтения.

## Инструменты агента

`read_file`, `write_file`, `search_files`, `file_info`, `list_dir`, `patch`,
`terminal`, `process_manage`, `web_search`, `web_extract`, `browser`,
`github`, `read_document` (PDF/DOCX/XLSX/CSV), `memory`, `skills_*`,
`session_search`, `delegate_task` (субагенты), `cronjob_manage`, `goal_manage`,
`a2a_run`, MCP-инструменты и плагины.

## Лимит шагов и черновик

- Настройки → **Лимит шагов агента**: положительное число или `inf`
  (без ограничения). `0` и другой текст недопустимы — агент использует 25.
- Промт сохраняется **в реальном времени** при вводе (draft.txt) — при
  закрытии или вылете приложения текст не пропадает.

## Безопасность

Опасные команды (`rm -rf`, `dd`, `mkfs`, `shutdown`, ...) блокируются, пока
агент не передаст `confirm='yes'`. Управляется флагом `safety_confirm`
(включён по умолчанию).
