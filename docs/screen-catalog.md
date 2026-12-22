# Каталог экранов TikTokProgrev

Дата изучения: 23 декабря 2026 г. Android 10–16. Код: `ScreenCatalog.kt`, `Rules.kt`, `Feed.kt`, `FeedService.kt`. Каталог содержит несколько сотен нормализуемых вариантов подписей. RU/EN — основной набор; SV/FI/DE/ES/FR/PT/ZH/JA — дополнительные языковые варианты, включая переводы ожидаемых подписей, а не утверждение, что каждый вариант найден в каждом релизе приложения. Приватные фото пользователя не входят в репозиторий.

| Экран | Примеры видимых признаков | Действие | Источник/проверка |
|---|---|---|---|
| Обычный ролик | Рекомендации, лайк, поделиться, комментарии | Существующий цикл, только доступные однозначные кнопки | Синтетическая лента, ранее проверенные RU/EN подписи |
| Одиночное и групповое LIVE | Сейчас в эфире; Нажмите для просмотра + Ведущий/Запросить | Свайп вверх, до двух повторов в других точках; без входа в эфир | Фото пользователя 22.12, имитатор 1.1.8 |
| Фото/карусель | Фото 1 из 5, Photo mode, 1/5 у верхнего правого края | Длинный свайп, без лайков или сохранения; дробь только в подходящей зоне | [Photo Mode, TikTok Newsroom](https://newsroom.tiktok.com/inspiring-creativity-with-our-new-editing-tools?lang=en-ZA); имитатор |
| Опрос и оценка рекламы | Вопрос, Да/Нет, отправить; Poll/Vote | Пропустить длинным свайпом, не отвечать | Ранее присланный экран, имитатор |
| Реклама и брендированный контент | Sponsored, Paid partnership, Реклама | Пропустить; не открывать рекламные ссылки | [Помощь TikTok о маркировке](https://support.tiktok.com/en/business-and-creator/creator-and-business-accounts/promoting-a-brand-product-or-service?invalid_lang=en-GB) |
| Торговая карточка | TikTok Shop, Shop now, купить сейчас | Пропустить, не покупать | [Рекомендации TikTok](https://support.tiktok.com/en/using-tiktok/exploring-videos/how-tiktok-recommends-content) |
| Рекомендация аккаунтов | People you may know / Возможно, вы знакомы, Follow | Пропустить, не подписываться | [Friends Tab](https://support.tiktok.com/en/using-tiktok/exploring-videos/friends-tab), рекомендация пользователей |
| Stories | Смотреть/ответить на историю | Пропустить, если это распознанная карточка в ленте | Дополнительные варианты подписей |
| Недоступный ролик/чувствительный контент | Видео недоступно, Sensitive content | Пропустить видимую карточку, не нажимать «показать» | [TikTok о возрастных ограничениях и модерации](https://newsroom.tiktok.com/evolving-our-approach-to-content-enforcement-ca?lang=en-CA) |
| Необязательная подсказка | Sync your contacts / Turn on notifications + Not now | Однократно выбрать явный отказ; при неизвестном/неизменном окне остановиться | [Friends Tab](https://support.tiktok.com/en/using-tiktok/exploring-videos/friends-tab), имитатор |
| Нет сети/загрузка | No network connection, Загрузка… | Ожидание до 90 с; один повтор загрузки при однозначной кнопке и сетевой ошибке, не при ограничении | Известные варианты интерфейса, имитатор |
| Слишком быстро | Вы нажимаете слишком быстро, Tapping too fast | Перерыв 30 с; продолжается только после исчезновения предупреждения, действие не повторяется | Фото/слова пользователя, [справка TikTok](https://support.tiktok.com/en/search?q=fyp+it+support), имитатор |
| Экранное время, сон, семейные настройки | Time to take a break?, Sleep reminder, Family Pairing | Остановить с причиной, не обходить лимиты | [TikTok о screen time](https://newsroom.tiktok.com/supporting-our-community-this-world-mental-health-day-and-beyond?lang=en) |
| Вход, возраст, проверка, CAPTCHA, ограничение аккаунта, платёж, обязательное обновление | Verify age, account banned, passcode, подтверждение оплаты | Остановить с причиной, не выполнять действия | [Правила и ограничения TikTok](https://support.tiktok.com/en/safety-hc/account-and-user-safety/content-violations-and-bans?invalid_lang=de) |
| Android-разрешения, другие приложения/клавиатура | Permission Controller Android/Google, ColorOS, запрос разрешения | Не нажимать разрешения, остановиться | [Android 13 notification permissions](https://developer.android.com/develop/ui/compose/notifications/notification-permission), [Android runtime permissions](https://developer.android.com/training/permissions/requesting) |
| Неизвестный экран | Нет достаточных достоверных признаков | Не нажимать координаты вслепую, записать причину | Защита от ошибочных действий |

## Проверки

- `RulesTest`: варианты подписей, отрицательные случаи, порядок предупреждений и карточек, геометрическая проверка счётчиков фото, интервал 720 минут.
- В имитаторе доступны сценарии `photos`, `limit` и `catalog`. В конце `catalog` девятый ролик сменяется сразу после лайка, а десятый — после копирования. Следующий ролик должен пройти весь цикл до свайпа. На двенадцатом экране служба должна остановиться без нажатий. Имитатор не отправляет запросы в TikTok.
- Устройство и разметка TikTok зависят от версии Android, модели телефона, языка, A/B-экспериментов и аккаунта. Работа каждой комбинации на физическом телефоне не подтверждена. Если появляется нераспознанное окно, журнал фиксирует категорию сбоя без сохранения текстов роликов, паролей, снимков экрана и иных личных данных.
