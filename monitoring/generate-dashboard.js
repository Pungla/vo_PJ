// Генератор дашборда Grafana для sentiment-api: node monitoring/generate-dashboard.js
const fs = require('fs');

const OUT = __dirname;   // файлы пишутся рядом со скриптом (каталог monitoring/)
const PROM = { type: 'prometheus', uid: 'prometheus' };
const APP = 'namespace="sentiment", application="sentiment-api"';
const API = `${APP}, uri="/api/sentiment"`;
const CNT = 'namespace="sentiment", container="sentiment-api"';
const HPA = 'namespace="sentiment", horizontalpodautoscaler="sentiment-api"';

let id = 0;
const nextId = () => ++id;
const q = (expr, legend, extra = {}) => ({ datasource: PROM, editorMode: 'code', expr, legendFormat: legend, range: true, ...extra });
const refs = targets => targets.map((t, i) => ({ refId: String.fromCharCode(65 + i), ...t }));

function row(title, y) {
  return { id: nextId(), type: 'row', title, collapsed: false, gridPos: { h: 1, w: 24, x: 0, y }, panels: [] };
}

function ts(title, gridPos, targets, unit, extra = {}) {
  return {
    id: nextId(), type: 'timeseries', title, datasource: PROM, gridPos, targets: refs(targets),
    description: extra.description || '',
    fieldConfig: {
      defaults: {
        unit, min: extra.min, max: extra.max, decimals: extra.decimals,
        custom: {
          lineWidth: 2, fillOpacity: extra.fill ?? 10, showPoints: 'never', spanNulls: true,
          stacking: { mode: extra.stack ? 'normal' : 'none', group: 'A' },
          thresholdsStyle: { mode: extra.thresholds ? 'line+area' : 'off' },
        },
        thresholds: extra.thresholds || { mode: 'absolute', steps: [{ color: 'green', value: null }] },
      },
      overrides: extra.overrides || [],
    },
    options: {
      legend: { displayMode: 'table', placement: 'bottom', calcs: ['lastNotNull', 'max'] },
      tooltip: { mode: 'multi', sort: 'desc' },
    },
  };
}

function stat(title, gridPos, targets, unit, extra = {}) {
  return {
    id: nextId(), type: 'stat', title, datasource: PROM, gridPos,
    targets: refs(targets.map(t => ({ ...t, instant: true, range: false }))),
    description: extra.description || '',
    fieldConfig: {
      defaults: {
        unit, decimals: extra.decimals,
        thresholds: extra.thresholds || { mode: 'absolute', steps: [{ color: 'blue', value: null }] },
        color: { mode: 'thresholds' },
      },
      overrides: [],
    },
    options: {
      reduceOptions: { calcs: ['lastNotNull'], fields: '', values: false },
      colorMode: 'background', graphMode: 'none', justifyMode: 'center', textMode: extra.textMode || 'value',
      orientation: 'horizontal',
    },
  };
}

const panels = [];
let y = 0;

// ---------- Обзор
panels.push(row('Обзор сервиса', y)); y += 1;
panels.push(stat('Готовые реплики', { h: 4, w: 4, x: 0, y }, [
  q('kube_deployment_status_replicas_available{namespace="sentiment", deployment="sentiment-api"}', 'готовы'),
], 'short', { description: 'kube-state-metrics: kube_deployment_status_replicas_available' }));
panels.push(stat('HPA: текущие → желаемые', { h: 4, w: 5, x: 4, y }, [
  q(`kube_horizontalpodautoscaler_status_current_replicas{${HPA}}`, 'текущие'),
  q(`kube_horizontalpodautoscaler_status_desired_replicas{${HPA}}`, 'желаемые'),
], 'short', { textMode: 'value_and_name', thresholds: { mode: 'absolute', steps: [{ color: 'purple', value: null }] } }));
panels.push(stat('Запросов в секунду', { h: 4, w: 5, x: 9, y }, [
  q(`sum(rate(http_server_requests_seconds_count{${API}}[1m]))`, 'RPS'),
], 'reqps', { decimals: 0, thresholds: { mode: 'absolute', steps: [{ color: 'green', value: null }] } }));
panels.push(stat('Задержка p95', { h: 4, w: 5, x: 14, y }, [
  q(`histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{${API}}[1m])))`, 'p95'),
], 's', { decimals: 1, thresholds: { mode: 'absolute', steps: [
  { color: 'green', value: null }, { color: 'orange', value: 0.1 }, { color: 'red', value: 0.5 }] } }));
panels.push(stat('Ошибки 5xx', { h: 4, w: 5, x: 19, y }, [
  q(`sum(rate(http_server_requests_seconds_count{${APP}, status=~"5.."}[1m])) / sum(rate(http_server_requests_seconds_count{${APP}}[1m])) or vector(0)`, '5xx'),
], 'percentunit', { decimals: 2, thresholds: { mode: 'absolute', steps: [
  { color: 'green', value: null }, { color: 'red', value: 0.01 }] } }));
y += 4;

// ---------- Масштабирование
panels.push(row('Нагрузка и масштабирование (HPA по CPU)', y)); y += 1;
panels.push(ts('Запросы в секунду по подам', { h: 8, w: 12, x: 0, y }, [
  q(`sum by (pod) (rate(http_server_requests_seconds_count{${API}}[1m]))`, '{{pod}}'),
], 'reqps', { stack: true, fill: 30, description: 'Micrometer: http_server_requests_seconds_count, uri=/api/sentiment' }));
panels.push(ts('Реплики: HPA и Deployment', { h: 8, w: 12, x: 12, y }, [
  q(`kube_horizontalpodautoscaler_status_desired_replicas{${HPA}}`, 'желаемые (HPA)'),
  q(`kube_horizontalpodautoscaler_status_current_replicas{${HPA}}`, 'текущие (HPA)'),
  q('kube_deployment_status_replicas_available{namespace="sentiment", deployment="sentiment-api"}', 'готовые поды'),
  q(`kube_horizontalpodautoscaler_spec_max_replicas{${HPA}}`, 'максимум'),
  q(`kube_horizontalpodautoscaler_spec_min_replicas{${HPA}}`, 'минимум'),
], 'short', { fill: 0, min: 0, decimals: 0, overrides: [
  { matcher: { id: 'byRegexp', options: 'максимум|минимум' },
    properties: [{ id: 'custom.lineStyle', value: { fill: 'dash', dash: [10, 10] } }, { id: 'color', value: { mode: 'fixed', fixedColor: 'gray' } }] }] }));
y += 8;
panels.push(ts('Загрузка CPU относительно requests — метрика HPA', { h: 8, w: 12, x: 0, y }, [
  q(`100 * sum(rate(container_cpu_usage_seconds_total{${CNT}}[1m])) / sum(kube_pod_container_resource_requests{${CNT}, resource="cpu"})`, 'среднее по подам'),
], 'percent', { min: 0, fill: 15, description: 'Цель HPA: 50 % от requests.cpu (200m)',
  thresholds: { mode: 'absolute', steps: [{ color: 'transparent', value: null }, { color: 'red', value: 50 }] } }));
panels.push(ts('CPU по подам, ядра', { h: 8, w: 12, x: 12, y }, [
  q(`sum by (pod) (rate(container_cpu_usage_seconds_total{${CNT}}[1m]))`, '{{pod}}'),
], 'short', { min: 0, decimals: 2, description: 'cAdvisor: container_cpu_usage_seconds_total; requests = 0.2, limits = 1' }));
y += 8;

// ---------- Модель
panels.push(row('ИИ-модель тональности', y)); y += 1;
panels.push(ts('Предсказания по классам, в секунду', { h: 8, w: 10, x: 0, y }, [
  q(`sum by (sentiment) (rate(sentiment_predictions_total{${APP}}[1m]))`, '{{sentiment}}'),
], 'ops', { stack: true, fill: 35, overrides: [
  { matcher: { id: 'byName', options: 'positive' }, properties: [{ id: 'color', value: { mode: 'fixed', fixedColor: 'green' } }] },
  { matcher: { id: 'byName', options: 'negative' }, properties: [{ id: 'color', value: { mode: 'fixed', fixedColor: 'red' } }] },
  { matcher: { id: 'byName', options: 'neutral' }, properties: [{ id: 'color', value: { mode: 'fixed', fixedColor: 'blue' } }] }] }));
panels.push({
  id: nextId(), type: 'piechart', title: 'Классы за выбранный период', datasource: PROM,
  gridPos: { h: 8, w: 6, x: 10, y },
  targets: refs([q(`sum by (sentiment) (increase(sentiment_predictions_total{${APP}}[$__range]))`, '{{sentiment}}', { instant: true, range: false })]),
  fieldConfig: { defaults: { unit: 'short', decimals: 0 }, overrides: [
    { matcher: { id: 'byName', options: 'positive' }, properties: [{ id: 'color', value: { mode: 'fixed', fixedColor: 'green' } }] },
    { matcher: { id: 'byName', options: 'negative' }, properties: [{ id: 'color', value: { mode: 'fixed', fixedColor: 'red' } }] },
    { matcher: { id: 'byName', options: 'neutral' }, properties: [{ id: 'color', value: { mode: 'fixed', fixedColor: 'blue' } }] }] },
  options: { pieType: 'donut', reduceOptions: { calcs: ['lastNotNull'], fields: '', values: false },
    legend: { displayMode: 'table', placement: 'right', values: ['value', 'percent'] }, tooltip: { mode: 'single' } },
});
panels.push(ts('Время инференса модели', { h: 8, w: 8, x: 16, y }, [
  q(`sum(rate(sentiment_inference_seconds_sum{${APP}}[1m])) / sum(rate(sentiment_inference_seconds_count{${APP}}[1m]))`, 'среднее'),
  q(`max(sentiment_inference_seconds_max{${APP}})`, 'максимум'),
], 's', { fill: 0, description: 'Micrometer Timer sentiment.inference: только вызов модели, без HTTP (среднее = sum / count)' }));
y += 8;

// ---------- HTTP и JVM
panels.push(row('HTTP и JVM', y)); y += 1;
panels.push(ts('Задержка HTTP /api/sentiment', { h: 8, w: 8, x: 0, y }, [
  q(`histogram_quantile(0.5, sum by (le) (rate(http_server_requests_seconds_bucket{${API}}[1m])))`, 'p50'),
  q(`histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{${API}}[1m])))`, 'p95'),
  q(`histogram_quantile(0.99, sum by (le) (rate(http_server_requests_seconds_bucket{${API}}[1m])))`, 'p99'),
], 's', { fill: 0 }));
panels.push(ts('Heap JVM по подам', { h: 8, w: 8, x: 8, y }, [
  q(`sum by (pod) (jvm_memory_used_bytes{${APP}, area="heap"})`, '{{pod}}'),
], 'bytes', { fill: 0 }));
panels.push(ts('CPU процесса JVM (Micrometer)', { h: 8, w: 8, x: 16, y }, [
  q(`process_cpu_usage{${APP}}`, '{{pod}}'),
], 'percentunit', { fill: 0, min: 0, description: 'Доля CPU, доступного контейнеру (limits.cpu = 1)' }));

const dashboard = {
  uid: 'sentiment-api', title: 'Sentiment API — ИИ-сервис в Kubernetes',
  description: 'Нагрузка, масштабирование (HPA), метрики модели тональности, HTTP и JVM',
  tags: ['sentiment', 'spring-boot', 'hpa', 'minikube'],
  timezone: 'browser', editable: true, graphTooltip: 1, schemaVersion: 39, version: 1,
  refresh: '10s', time: { from: 'now-30m', to: 'now' },
  templating: { list: [] }, annotations: { list: [] },
  panels,
};

fs.writeFileSync(`${OUT}/grafana-dashboard-sentiment.json`, JSON.stringify(dashboard, null, 2) + '\n');
const indented = JSON.stringify(dashboard, null, 2).split('\n').map(l => '    ' + l).join('\n');
fs.writeFileSync(`${OUT}/grafana-dashboard-configmap.yaml`,
`# Дашборд для Grafana из kube-prometheus-stack: sidecar загружает ConfigMap с меткой grafana_dashboard=1.
# Файл сгенерирован из grafana-dashboard-sentiment.json.
apiVersion: v1
kind: ConfigMap
metadata:
  name: grafana-dashboard-sentiment
  namespace: monitoring
  labels:
    grafana_dashboard: "1"
data:
  sentiment-api.json: |
${indented}
`);
console.log('panels:', panels.length, '-> written to', OUT);
