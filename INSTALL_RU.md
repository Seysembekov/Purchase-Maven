# PROCURA — frontend для Purchase Management

Комплект добавляет React-интерфейс к текущим Auth Service, Purchase Service и Nginx Gateway.
Дизайн сдержанный: тёмная боковая панель, светлый рабочий фон, карточки заявок, без градиентов и декоративных AI-эффектов.

## Что реализовано

- Вход и самостоятельная регистрация через текущий Auth Service.
- Токены сохраняются в `sessionStorage`; при `401` frontend использует существующий `/api/v1/auth/refresh` и меняет пару токенов.
- Роль читается из ответа `/api/me`. В интерфейсе REQUESTER нет менеджерской очереди и кнопок одобрения/подтверждения.
- REQUESTER получает с сервера только свои заявки, может создавать заявку и отправлять черновик на согласование.
- MANAGER получает все заявки, видит отдельную очередь `SUBMITTED` и может одобрить заявку, подтвердить наличие, а затем получение. Для заявок с UUID автора frontend запрашивает его username через manager-only `GET /api/v1/users/{id}`.
- В карточке заявки отображаются пять стадий: `DRAFT → SUBMITTED → APPROVED → ORDERED → COMPLETED`.
- Детали показывают журнал истории из существующего endpoint `/history`.
- Все запросы идут через относительные `/api/...` адреса на том же домене; отдельный CORS не требуется.
- Frontend собирается в отдельный Nginx-контейнер. Текущий Gateway маршрутизирует `/api/...` в backend, а остальные пути — в frontend.

## Важная backend-добавка

В исходном Purchase Service нет метода `GET /api/v1/purchases` для списка. Поэтому в комплекте есть `backend-patch/list-purchases.patch`.

Он добавляет:

- `GET /api/v1/purchases`;
- серверную фильтрацию: REQUESTER получает записи только со своим `created_by`, MANAGER получает все;
- явное разрешение GET для корневого пути списка в `SecurityConfig`;
- интеграционный тест, который проверяет, что обычный пользователь не получает чужие заявки, а менеджер видит обе.

**Не заменяйте серверную фильтрацию frontend-фильтром.** Скрытие кнопок в React — только UX; настоящая защита остаётся в Spring Security и в PurchaseService.

## Как добавить в текущий репозиторий (PowerShell)

Откройте PowerShell в корне репозитория — там, где находятся `compose.yaml`, `auth-service` и `purchase-service`.
Сначала создайте отдельную ветку и убедитесь, что рабочее дерево чистое:

```powershell
git status --short
git switch -c feature/react-purchase-frontend
```

Распакуйте `purchase-management-frontend-kit.zip` в отдельную папку рядом с проектом или внутри него, например в `frontend-integration`.
Если архив распакован в `frontend-integration`, выполните из корня репозитория:

```powershell
New-Item -ItemType Directory -Force .\frontend | Out-Null
Copy-Item .\frontend-integration\frontend\* .\frontend\ -Recurse -Force
Copy-Item .\frontend-integration\nginx\nginx.conf .\nginx\nginx.conf -Force
Copy-Item .\frontend-integration\docker-compose.registry.yml .\docker-compose.registry.yml -Force
Copy-Item .\frontend-integration\.github\workflows\ci-cd.yaml .\.github\workflows\ci-cd.yaml -Force

git apply .\frontend-integration\backend-patch\list-purchases.patch
git apply .\frontend-integration\compose.frontend.patch
```

Если ваш действующий workflow называется `ci-cd.yml`, а не `ci-cd.yaml`, **обновите существующий файл**, а не оставляйте два workflows. Для этого скопируйте `.github\workflows\ci-cd.yaml` поверх своего действующего файла с его текущим именем.

Если `git apply` сообщает, что patch не применим, не используйте `--reject` или `--3way` наугад. Посмотрите, какие строки изменились в ваших версиях `PurchaseController.java`, `PurchaseService.java`, `PurchaseJpa.java`, `SecurityConfig.java` или `compose.yaml`, и внесите те же небольшие изменения вручную.

## Что меняется в Compose

`compose.frontend.patch` добавляет сервис `frontend`:

- собирает React-приложение из `./frontend`;
- проверяет готовность Nginx frontend healthcheck-командой;
- не публикует frontend-контейнер напрямую в интернет;
- Gateway ждёт, пока frontend станет healthy.

Существующий Gateway по-прежнему единственная публичная точка входа на порту `80`.
`nginx/nginx.conf` направляет:

- `/api/v1/auth/**`, `/api/v1/users/**`, `/api/me` → Auth Service;
- `/api/v1/purchases/**` → Purchase Service;
- `/healthz` → health endpoint Gateway;
- остальные пути → frontend.

`docker-compose.registry.yml` добавляет GHCR-образ `purchase-management-frontend`.
Workflow `ci-cd.yaml` проверяет React build, публикует третий образ и обновляет его на Oracle VM вместе с двумя backend-образами.

## Проверка перед push

```powershell
$env:IMAGE_NAMESPACE = "ghcr.io/ci"
$env:IMAGE_TAG = "ci"
docker compose -f compose.yaml -f docker-compose.registry.yml config --quiet

cd frontend
npm install
npm run build
cd ..

cd purchase-service
mvn -B verify
cd ..
```

После успешной проверки:

```powershell
git status --short
git add frontend nginx/nginx.conf compose.yaml docker-compose.registry.yml .github/workflows/ci-cd.yaml `
  purchase-service/src/main/java/purchase/config/PurchaseService.java `
  purchase-service/src/main/java/purchase/handler/PurchaseController.java `
  purchase-service/src/main/java/purchase/persistence/PurchaseJpa.java `
  purchase-service/src/main/java/purchase/security/SecurityConfig.java `
  purchase-service/src/test/java/purchase/handler/PurchaseControllerTest.java
git commit -m "Add role-aware React purchase frontend"
git push -u origin feature/react-purchase-frontend
```

Создайте Pull Request в основную ветку. После merge в default branch GitHub Actions выполнит публикацию и деплой. Ветка PR запускает проверки CI, но не публикует и не разворачивает образы.

## Как открыть

После успешного деплоя откройте корневой адрес сервера, например:

`http://<PUBLIC-IP>/`

Теперь `/` открывает React-интерфейс. `/healthz` остаётся технической проверкой Gateway.

## Учётная запись менеджера

Самостоятельная регистрация через `/api/v1/auth/register` создаёт только `REQUESTER` — это намеренно. Чтобы войти в менеджерский интерфейс, используйте уже существующую учётную запись `MANAGER`, созданную через bootstrap или контролируемое создание менеджера. Frontend не содержит переключателя роли и не позволяет пользователю назначить себе MANAGER.

## Ограничение текущего API

В текущем API нет редактирования заявки и отдельного статуса `REJECTED`; поэтому интерфейс не рисует несуществующие функции. Поддержанный жизненный цикл соответствует серверным правилам:

`DRAFT → SUBMITTED → APPROVED → ORDERED → COMPLETED`

`APPROVED` требует успешной проверки Budget Service. Подтверждение наличия и получения доступны менеджеру только на соответствующих стадиях.
