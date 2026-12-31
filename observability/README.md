# REMSFAL observability dashboard

In the development Grafana instance, open **Dashboards → New → Import** and select `issue-workflow-dashboard.json`. Choose the Prometheus and Tempo datasources provided by `otel-lgtm`.

The dashboard shows estimated HTTP request totals, requests per second, response codes (including 403 and grouped 4xx), the 5xx error ratio, average latency, Kafka issue-event producer throughput, and JVM memory by service. The 4xx series includes the individual 4xx codes shown in the same graph. Request totals count HTTP requests across reporting services and can be fractional. Missing data can mean that a service has not exported the relevant metric.

To inspect the tenant closure workflow, close an assigned issue in the frontend and find the request under **REMSFAL traces**. Click its trace ID and choose **Open trace waterfall**. Look for the frontend request, ticketing, Kafka, platform, and notification spans where present. Check Mailpit separately to confirm the email arrived. The trace link uses the development Grafana root path and organization 1.
