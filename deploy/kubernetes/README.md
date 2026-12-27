<img src="../../docs/assets/banner.svg" width="100%" alt="Brightforth">

# <img src="../../docs/assets/icons/cloud.svg" width="28" height="28" alt="">&nbsp;brightforth-ai-service on Kubernetes

![Kubernetes 1.28 or newer](https://img.shields.io/badge/Kubernetes-1.28%2B-2563EB?labelColor=101014) ![Port 9106](https://img.shields.io/badge/Port-9106-4B4B57?labelColor=101014) ![Secrets from .env](https://img.shields.io/badge/Secrets-from%20.env-1F7A4D?labelColor=101014)

<img src="../../docs/assets/flow.svg" width="100%" alt="">

<img src="../../docs/assets/divider.svg" width="100%" alt="">

## <img src="../../docs/assets/icons/folder.svg" width="22" height="22" alt="">&nbsp;Files

| File | What it is |
|---|---|
| `ai.yaml` | The Deployment, the Service and any storage this service needs |
| `kustomization.yaml` | Lets the platform, or `kubectl`, pick this folder up |
| `k8s.sh` | Builds and deploys this service alone |

## <img src="../../docs/assets/icons/bolt.svg" width="22" height="22" alt="">&nbsp;Deploy this service

You need Docker, `kubectl`, a cluster, a filled-in `.env`, and the `brightforth` repository cloned next to this one. The settings are in its `deploy/kubernetes/settings.conf`.

```bash
bash deploy/kubernetes/k8s.sh build
bash deploy/kubernetes/k8s.sh up
bash deploy/kubernetes/k8s.sh logs
```

Run `up` again after changing `.env`, and `build` then `up` after changing code. Requests that need another service work only once that service is running too.

To deploy the whole platform, follow the `README.md` in `brightforth/deploy/kubernetes`.
