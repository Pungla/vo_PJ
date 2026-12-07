# sentiment-k8s — ИИ-сервис анализа тональности в Kubernetes (Minikube)

Итоговый проект по дисциплине: Java-приложение с моделью анализа тональности текста, упакованное в Docker-образ меньше 150 МБ и развёрнутое в двухузловом кластере Minikube. В кластере работают Deployment на 3 реплики, Service типа LoadBalancer, Ingress для `/api`, HPA по CPU и мониторинг на Prometheus и Grafana (kube-prometheus-stack).

![Архитектура](docs/screenshots/00-architecture.png)

## Стек

| Компонент | Версия |
|---|---|
| Minikube (драйвер docker, среда выполнения containerd 2.3.4) | v1.39.0, 2 узла |
| Kubernetes | v1.37.0 |
| Java / Spring Boot (Web, Actuator, Micrometer Prometheus) | 21 / 3.5.16 |
| Контроллер Ingress — Traefik (Helm-чарт traefik/traefik 43.1.0) | v3.8.0 |
| Helm-чарт kube-prometheus-stack 94.5.0: Prometheus / Grafana / Prometheus Operator | v3.16.0 / 13.3.2 / v0.95.2 |
| metrics-server (аддон Minikube) | v0.9.0 |
| Нагрузочный тест — fortio | 1.77.0 |

## Структура репозитория

```
app/                      Java-приложение (Spring Boot) и Dockerfile
  src/main/java/...       REST API, модель (наивный Байес), метрики
  src/main/resources/     application.yaml, обучающий корпус модели
  src/test/java/...       тесты модели и контроллера (13 тестов)
k8s/                      Namespace, Deployment (3 реплики), Service (LoadBalancer), Ingress, HPA
platform/                 values для Traefik (контроллер Ingress)
monitoring/               values kube-prometheus-stack, PodMonitor, дашборд Grafana (JSON и ConfigMap)
load-test/                Job fortio для проверки автомасштабирования
docs/screenshots/         скриншоты выполнения всех шагов
```

## Приложение

REST API на Spring Boot 3.5 (Java 21). Модель — мультиномиальный наивный байесовский классификатор со сглаживанием Лапласа. Она понимает русский и английский текст и учитывает отрицания («не нравится» → `not_нравится`). Модель обучается при старте приложения на встроенном размеченном корпусе (120 примеров, словарь 325 слов) за десятки миллисекунд.

| Метод | Путь | Описание |
|---|---|---|
| GET | `/api/sentiment?text=hello` | `{"sentiment":"positive","confidence":0.595,"scores":{...},"pod":"...","node":"..."}` |
| POST | `/api/sentiment` | тело `{"text":"..."}` |
| GET | `/api/model` | сведения о модели |
| GET | `:8081/actuator/health/{liveness,readiness}` | пробы Kubernetes (readiness учитывает загрузку модели) |
| GET | `:8081/actuator/prometheus` | метрики для Prometheus |

Actuator вынесен на отдельный порт 8081: наружу через Service и Ingress он не публикуется, метрики оттуда читает Prometheus по PodMonitor. Собственные метрики приложения: `sentiment_predictions_total{sentiment}`, `sentiment_inference_seconds`, `sentiment_model_vocabulary`.

## Образ меньше 150 МБ

Многоэтапный [Dockerfile](app/Dockerfile): Maven собирает и тестирует приложение, `jdeps` определяет нужные модули JDK, `jlink` собирает из них урезанную JRE. Рабочий образ построен на `alpine:3.22` и запускается от непривилегированного пользователя (UID 10001), слои Spring Boot разложены отдельно.

| | Размер |
|---|---|
| Образ `sentiment-api:1.0.0`, сумма слоёв | **99,3 МБ** |
| Сжатый размер (registry, узлы кластера) | **67,4 МБ** |
| Для сравнения: базовый образ `eclipse-temurin:21-jre-alpine` без приложения | ≈218 МБ |

Примечание: в Docker с хранилищем образов containerd команда `docker images` показывает в колонке размера «место на диске», то есть сумму распакованных слоёв и сжатых блобов (около 167 МБ). Размер самого образа видно в `docker history` и `docker image inspect`.

![Сборка](docs/screenshots/10-docker-build.png)
![Размер образа](docs/screenshots/11-image-size.png)

## Быстрый старт

Нужны Docker, Minikube, kubectl и Helm. Команды выполняются из корня репозитория.

```bash
# 1. Кластер из двух узлов
minikube start --cpus=4 --memory=8192mb --nodes=2
minikube addons enable metrics-server

# 2. Образ: сборка и загрузка в оба узла
docker build -t sentiment-api:1.0.0 app/
minikube image load sentiment-api:1.0.0

# 3. Контроллер Ingress (Traefik) и внешние IP для LoadBalancer
helm repo add traefik https://traefik.github.io/charts
helm install traefik traefik/traefik -n traefik --create-namespace -f platform/traefik-values.yaml
minikube tunnel            # в отдельном терминале, держать открытым

# 4. Приложение: Deployment, Service, Ingress, HPA
kubectl apply -f k8s/
kubectl get pods,svc,ingress,hpa -n sentiment

# 5. Мониторинг: Prometheus + Grafana
helm repo add prometheus-community https://prometheus-community.github.io/helm-charts
helm install prometheus prometheus-community/kube-prometheus-stack -n monitoring --create-namespace \
  -f monitoring/kube-prometheus-stack-values.yaml
kubectl apply -f monitoring/podmonitor.yaml -f monitoring/grafana-dashboard-configmap.yaml
```

Проверка:

```bash
curl 'http://127.0.0.1:8080/api/sentiment?text=hello'                 # напрямую через Service LoadBalancer
curl -G --data-urlencode 'text=Отличный сервис!' http://127.0.0.1/api/sentiment   # через Ingress (Traefik)
kubectl port-forward -n monitoring svc/prometheus-grafana 3000:80     # Grafana: http://localhost:3000
kubectl get secret -n monitoring prometheus-grafana -o jsonpath='{.data.admin-password}' | base64 -d
```

## Проверка автомасштабирования

```bash
kubectl apply -f load-test/mixed-traffic.yaml       # фоновый трафик из разных фраз (RU/EN)
kubectl apply -f load-test/fortio-job.yaml          # 6 минут нагрузки через Ingress, 32 соединения
kubectl get hpa -n sentiment -w                     # рост реплик 3 → 10
kubectl logs -n sentiment job/load-test | tail -30  # итог fortio: RPS и перцентили задержки
```

Результаты прогона:

| Показатель | Значение |
|---|---|
| Запросов за 6 минут / ошибок | 7 793 088 / 0 (100 % ответов с кодом 200) |
| Средняя интенсивность (fortio) | 21 647 запросов/с, пиковая (Prometheus) ≈26 тыс. запросов/с |
| Задержка: среднее / p50 / p99 | 1,48 / 1,12 / 5,65 мс |
| Пиковая загрузка CPU (метрика HPA) | 361 % от requests при цели 50 % |
| Масштабирование вверх | 3 → 4 → 8 → 10 реплик за ~2 мин, поды по 5 на каждом узле |
| Масштабирование вниз | 10 → 8 → 6 → 4 → 3 за ~3,5 мин после снятия нагрузки |

![Grafana: весь эксперимент](docs/screenshots/33-grafana-full-cycle.png)

Дашборд Grafana генерируется скриптом `node monitoring/generate-dashboard.js`, он записывает JSON и ConfigMap.

## Скриншоты

Все шаги задокументированы в [docs/screenshots](docs/screenshots): установка Minikube и диагностика кластера (01–07), код и Dockerfile (08–09), сборка, размер и запуск образа (10–12), развёртывание, LoadBalancer, Ingress и HPA (13–19), мониторинг (20–26), нагрузочный тест и масштабирование (27–33).

## Трудности и решения

- **Медленная загрузка с storage.googleapis.com и GitHub.** Скорость одного соединения ограничена примерно до 45–70 КБ/с. Решение — `aria2c` в 16 соединений: Minikube скачался за минуту (2,6 МиБ/с) вместо часа.
- **Minikube v1.39 по умолчанию использует containerd и берёт preload с GitHub.** Архив preload для containerd скачан из официального бакета Minikube на GCS с проверкой MD5, образ kicbase — из его зеркала на Docker Hub (тот же digest).
- **ingress-nginx выведен из поддержки** (Kubernetes SIG Network, март 2026). В качестве контроллера Ingress выбран Traefik. В Helm-чарте 43.x изменилась схема values: тип сервиса задаётся в `service.spec.type`, журнал доступа — в `accessLog.enabled`.
- **`minikube tunnel` в WSL выдаёт LoadBalancer-сервисам адрес 127.0.0.1**, поэтому два сервиса на порту 80 конфликтуют. Service приложения переведён на порт 8080.
