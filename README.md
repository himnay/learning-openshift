# <span style="color:hsl(217,80%,58%)">learning-openshift</span>

A small Spring Boot service, and everything it takes to build and run it on **OpenShift**. The service is deliberately boring: five CRUD endpoints for books, stored in PostgreSQL. The subject is what surrounds it, the hand-written manifests in [`openshift/`](openshift/) and the ideas behind them.

This README first gets the app running, then explains OpenShift one concept at a time, using this app's own manifests as the examples. After that it compares OpenShift with plain Kubernetes, Amazon EKS and Cloud Foundry. The wiki note [learning-k8s-openshift.md](https://github.com/himnay/learning/blob/main/learning-k8s-openshift.md) covers the same ground as short questions and answers.

<a id="table-of-contents"></a>
## <span style="color:hsl(355,80%,58%)"><a name="h-00-table-of-contents"><img src="images/icons/heading/README/00-table-of-contents.svg" height="36" align="middle" alt="Table of Contents"></a></span>

1. 🏗️ [The big picture](#1-the-big-picture)
2. 🚀 [Quick start](#2-quick-start)
   - 2.1 [On your machine](#21-on-your-machine)
   - 2.2 [On OpenShift](#22-on-openshift)
   - 2.3 [On OpenShift with one command](#23-on-openshift-with-one-command)
   - 2.4 [Logs in Splunk](#24-logs-in-splunk)
3. ☸️ [OpenShift, one concept at a time](#3-openshift-one-concept-at-a-time)
   - 3.1 [What OpenShift is](#31-what-openshift-is)
   - 3.2 [How the platform is put together](#32-how-the-platform-is-put-together)
   - 3.3 [Project: a namespace with an owner](#33-project-a-namespace-with-an-owner)
   - 3.4 [BuildConfig and ImageStream: from source to image](#34-buildconfig-and-imagestream-from-source-to-image)
   - 3.5 [Deployment: running the image](#35-deployment-running-the-image)
   - 3.6 [Probes: is this pod alive, and is it ready?](#36-probes-is-this-pod-alive-and-is-it-ready)
   - 3.7 [Route: the way in from outside](#37-route-the-way-in-from-outside)
   - 3.8 [Security: what a pod may do, and whom it may call](#38-security-what-a-pod-may-do-and-whom-it-may-call)
   - 3.9 [Templates: many manifests with parameters](#39-templates-many-manifests-with-parameters)
   - 3.10 [Operators: software that runs software](#310-operators-software-that-runs-software)
   - 3.11 [Scaling and staying available](#311-scaling-and-staying-available)
4. ⚖️ [How OpenShift compares](#4-how-openshift-compares)
   - 4.1 [With plain Kubernetes and Amazon EKS](#41-with-plain-kubernetes-and-amazon-eks)
   - 4.2 [With Kubernetes you install yourself (kOps, kubeadm)](#42-with-kubernetes-you-install-yourself-kops-kubeadm)
   - 4.3 [With Cloud Foundry](#43-with-cloud-foundry)
   - 4.4 [Which one, when?](#44-which-one-when)
5. 📦 [Manifest reference](#5-manifest-reference)
6. 🔧 [`oc` commands](#6-oc-commands)
7. 📖 [The application](#7-the-application)
   - 7.1 [Stack](#71-stack)
   - 7.2 [REST API](#72-rest-api)
   - 7.3 [Tests](#73-tests)
   - 7.4 [Where things are](#74-where-things-are)
   - 7.5 [Commands](#75-commands)
8. 🐛 [Troubleshooting](#8-troubleshooting)
9. 🔗 [References](#9-references)
10. 💬 [Interview talking points](#10-interview-talking-points)

---

<a id="1-the-big-picture"></a>
## <span style="color:hsl(132,80%,58%)">1. 🏗️ <a name="h-01-the-big-picture"><img src="images/icons/heading/README/01-the-big-picture.svg" height="36" align="middle" alt="The big picture"></a></span>

A request from outside the cluster passes a Route and a Service before it reaches the app:

<img src="images/diagrams/readme-01-the-big-picture.jpg" width="412" alt="The big picture">

The **Route** gives the app a public address and handles TLS. The **Service** is a stable internal address that spreads requests over the app's pods. The pods find the database the same way, through a second Service.

On your own machine none of this is needed: Docker Compose runs PostgreSQL and Maven runs the app. The code is the same in both places. Only the environment variables with the database address differ, and that is why an app like this can move between platforms.

---

<a id="2-quick-start"></a>
## <span style="color:hsl(270,80%,58%)">2. 🚀 <a name="h-02-quick-start"><img src="images/icons/heading/README/02-quick-start.svg" height="36" align="middle" alt="Quick start"></a></span>

<a id="21-on-your-machine"></a>
### <span style="color:hsl(47,80%,50%)">2.1 On your machine</span>

```bash
docker compose -f docker-compose.postgres.yml up -d --wait   # port 5432
mvn spring-boot:run         # Flyway creates the table at startup
curl http://localhost:8080/actuator/health
```

The database is a PostgreSQL container that all my projects share (`docker-compose.postgres.yml`, the same file in every repo). If it runs already, the command changes nothing. The tables of this project are in the schema `openshift`.

[Section 7.2](#72-rest-api) has requests to try.

<a id="22-on-openshift"></a>
### <span style="color:hsl(185,80%,58%)">2.2 On OpenShift</span>

You need a cluster. **Red Hat OpenShift Local** (its command is still `crc`) runs a single-node cluster in a virtual machine on your laptop.

You also need an internal Maven repository. The build runs inside the cluster and has to find this project's parent POMs, `super-pom` and `learning-bom`, which are not on Maven Central. The header of the [`Dockerfile`](Dockerfile) says how to point the build at your repository. The cluster builds what is on GitHub, not your local files, so make that change in a fork, push it, and put the fork's address into `buildconfig-docker.yaml`. Without the parent POMs, the build stops with `Non-resolvable parent POM`.

```bash
# 1. Start a local cluster (setup is needed once)
crc setup
crc start
eval $(crc oc-env)                                # puts oc on the PATH

# 2. Log in and create a Project, OpenShift's version of a namespace
oc login -u developer https://api.crc.testing:6443
oc new-project learning-openshift

# 3. Configuration, database, and the network objects
oc apply -f openshift/configmap.yaml
oc apply -f openshift/secret.yaml                 # placeholder password, see the file
oc apply -f openshift/postgres.yaml
oc apply -f openshift/service.yaml
oc apply -f openshift/route.yaml

# 4. The build. Creating the BuildConfig also starts the first build
oc apply -f openshift/imagestream.yaml
oc apply -f openshift/buildconfig-docker.yaml
oc logs -f bc/learning-openshift-docker

# 5. The app, and its public address
oc apply -f openshift/deployment.yaml
oc get route learning-openshift -o jsonpath='{.spec.host}'
```

This is the smallest set that runs. The other manifests add limits, autoscaling and network rules; [section 5](#5-manifest-reference) lists them all.

<a id="23-on-openshift-with-one-command"></a>
### <span style="color:hsl(322,80%,58%)">2.3 On OpenShift with one command</span>

The [Template](#39-templates-many-manifests-with-parameters) bundles build, Deployment, Service and Route. It expects `configmap.yaml`, `secret.yaml`, `postgres.yaml` and `service.yaml` to be applied first, because the app reads that configuration and needs the database.

```bash
oc process -f openshift/template.yaml \
  -p APP_NAME=learning-openshift \
  -p GIT_URI=https://github.com/himnay/learning-openshift.git \
  | oc apply -f -
```

<a id="24-logs-in-splunk"></a>
### <span style="color:hsl(100,80%,45%)">2.4 Logs in Splunk</span>

The application writes its log to the console as text, and as JSON to `logs/learning-openshift.log`. Splunk can collect this file and make it searchable. The code doesn't know about Splunk.

Splunk starts only when you accept its [General Terms](https://www.splunk.com/en_us/legal/splunk-general-terms.html). If you do, copy `.env.example` to `.env` and remove the `#` before the two settings. Then:

```bash
docker compose up -d splunk        # the first start takes a minute or two
docker compose rm -sfv splunk      # stop it and delete what it has collected
```

Open http://localhost:8000 (`admin` / `observability`), choose "Search & Reporting" and search for `index=services`. `index=services level=ERROR` shows only the errors.

Splunk reads the folder `logs` of this repo. Start the application in the main folder of the repo, or set `LOG_DIR`. All `learning-*` projects use port 8000 for Splunk, so run it for one project at a time. [learning-observability](https://github.com/himnay/learning-observability#9-logs-in-splunk) explains how it works, and how it is done in production.

---

<a id="3-openshift-one-concept-at-a-time"></a>
## <span style="color:hsl(100,80%,58%)">3. ☸️ <a name="h-03-openshift-one-concept-at-a-time"><img src="images/icons/heading/README/03-openshift-one-concept-at-a-time.svg" height="36" align="middle" alt="OpenShift, one concept at a time"></a></span>

<a id="31-what-openshift-is"></a>
### <span style="color:hsl(237,80%,58%)">3.1 What OpenShift is</span>

Kubernetes runs containers, but on its own it is not a complete platform. You still have to choose and install something that builds images, a registry to store them, a way in from outside, monitoring and a web console.

**OpenShift is a Kubernetes distribution that ships with those parts already chosen and connected.** Underneath it is real, conformant Kubernetes, so ordinary manifests work unchanged. On top it adds its own object types, stricter security defaults and a support contract from Red Hat. The full product name is OpenShift Container Platform (OCP). OKD is the free community version.

This picture shows which objects come from where. The orange ones are OpenShift's own, and the rest of this section explains them.

![OpenShift objects and Kubernetes objects](image/k8s-openshift-vs-k8s.png)

The picture is older than OCP 4. Today you would use a Deployment and a ReplicaSet instead of its Deployment Configuration and Replication Controller ([section 3.5](#35-deployment-running-the-image)).

<a id="32-how-the-platform-is-put-together"></a>
### <span style="color:hsl(15,80%,58%)">3.2 How the platform is put together</span>

![OpenShift architecture](image/k8s-openshift-architecture.png)

From the bottom up:

- **Nodes** run Red Hat Enterprise Linux CoreOS (RHCOS), an operating system that is replaced as a whole image instead of patched package by package. The cluster's Machine Config Operator updates it. Containers run on CRI-O.
- **Kubernetes** with etcd runs the workloads.
- **OpenShift's API extensions** add the new object types. Most of them (`Route`, `BuildConfig`, `ImageStream`, `DeploymentConfig`, `Project`, `Template`) are served by a second API server, `openshift-apiserver`. The Kubernetes API server passes requests on to it, so `oc` and `kubectl` see one single API.
- **Built-in services** include login, the image registry, the HAProxy router and the web console.

All of these parts are installed and upgraded by *Operators*, which [section 3.10](#310-operators-software-that-runs-software) explains.

<a id="33-project-a-namespace-with-an-owner"></a>
### <span style="color:hsl(152,80%,58%)">3.3 Project: a namespace with an owner</span>

A Kubernetes `Namespace` is only a way to group objects. Ordinary users can't create one until an administrator grants them the right, and somebody then has to write the access rules for it.

A `Project` **is** a Namespace, plus the missing part. Any user can run `oc new-project`, and OpenShift makes that user the administrator of the new Project and of nothing else. `oc projects` lists only the Projects you may enter. That makes it practical for many teams to share one cluster.

A shared cluster also needs limits, or one team could use up everything. Two ordinary Kubernetes objects provide them:

- a **ResourceQuota** ([`resourcequota.yaml`](openshift/resourcequota.yaml)) caps what the whole Project may use;
- a **LimitRange** ([`limitrange.yaml`](openshift/limitrange.yaml)) gives each container default limits, and refuses containers that ask for too much or too little.

OpenShift doesn't create these two for you. A cluster administrator applies them, or puts them into the template that `oc new-project` uses, so that every new Project gets them.

<a id="34-buildconfig-and-imagestream-from-source-to-image"></a>
### <span style="color:hsl(290,80%,58%)">3.4 BuildConfig and ImageStream: from source to image</span>

On most clusters an outside system such as GitHub Actions builds the image. OpenShift can do it inside the cluster, with two objects.

A **BuildConfig** describes a build: where the source is, how to build it, and where the image goes. This repo has one for each of the two common strategies:

<img src="images/tables/README/buildconfig-and-imagestream-from-source-to-image.webp" width="700" alt="Table: BuildConfig and ImageStream: from source to image (File, How it builds, Do you need a Dockerfile?, Who chooses the JDK?, Java version here)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: BuildConfig and ImageStream: from source to image -->
| | Docker strategy | Source-to-Image (S2I) |
|---|---|---|
| File | [`buildconfig-docker.yaml`](openshift/buildconfig-docker.yaml) | [`buildconfig-s2i.yaml`](openshift/buildconfig-s2i.yaml) |
| How it builds | runs this repo's [`Dockerfile`](Dockerfile) | puts the source into a *builder image* that already knows how to build and start a Maven project |
| Do you need a Dockerfile? | yes | no |
| Who chooses the JDK? | you | the builder image |
| Java version here | 27, on SapMachine images | 25 |

</details>

The last row is the price of S2I's convenience. Red Hat publishes OpenJDK builder images for long-term-support versions only (as of 2026), so there is none for Java 27. The S2I build therefore tells Maven to compile for Java 25.

An **ImageStream** is a named pointer to images, much like a Git branch is a named pointer to commits. Both builds push to `learning-openshift:latest`. When that tag moves to a new image, OpenShift notices, and this starts the next step without any outside tool:

<img src="images/diagrams/readme-02-buildconfig-and-imagestream-from-source-to-image.jpg" width="1000" alt="BuildConfig and ImageStream: from source to image">

A build can be started in several ways: by creating the BuildConfig, by `oc start-build`, by a new version of the base image, or, in the S2I file, by a GitHub webhook on every push.

<a id="35-deployment-running-the-image"></a>
### <span style="color:hsl(67,80%,50%)">3.5 Deployment: running the image</span>

[`deployment.yaml`](openshift/deployment.yaml) is a standard Kubernetes `Deployment` that keeps two pods running. One line in it is special to OpenShift: the annotation `image.openshift.io/triggers`. It connects the Deployment to the ImageStream tag and causes the last two steps in the diagram above.

You will also meet `DeploymentConfig`, OpenShift's own object from before Kubernetes had Deployments. It has been **deprecated since OCP 4.14**: it still works and gets security fixes, but new work should use `Deployment`. [`deploymentconfig.yaml`](openshift/deploymentconfig.yaml) is here for comparison, so don't apply both.

<img src="images/tables/README/deployment-running-the-image.webp" width="700" alt="Table: Deployment: running the image (Comes from, Creates pods through, Redeploys on a new image, Rollout strategies, Commands during a rollout (pre, mid, post hooks))">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: Deployment: running the image -->
| | `Deployment` | `DeploymentConfig` (deprecated) |
|---|---|---|
| Comes from | Kubernetes | OpenShift only |
| Creates pods through | ReplicaSet | ReplicationController |
| Redeploys on a new image | with the annotation above, on OpenShift | with an `ImageChange` trigger |
| Rollout strategies | rolling, recreate | rolling, recreate, custom |
| Commands during a rollout (`pre`, `mid`, `post` hooks) | no: use a Job or an init container | yes |

</details>

<a id="36-probes-is-this-pod-alive-and-is-it-ready"></a>
### <span style="color:hsl(205,80%,58%)">3.6 Probes: is this pod alive, and is it ready?</span>

Kubernetes asks each pod three different questions. Spring Boot Actuator answers them.

<img src="images/tables/README/probes-is-this-pod-alive-and-is-it-ready.webp" width="700" alt="Table: Probes: is this pod alive, and is it ready? (startup, liveness, readiness)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: Probes: is this pod alive, and is it ready? -->
| Probe | Question | Endpoint | If the answer is no |
|---|---|---|---|
| startup | Has the app started? | `/actuator/health/liveness` | wait; after 60 seconds, restart the container |
| liveness | Is the app stuck beyond repair? | `/actuator/health/liveness` | restart the container |
| readiness | Can it serve requests now? | `/actuator/health/readiness` | send it no traffic, but leave it running |

</details>

**Only readiness includes the database.** If PostgreSQL goes down, restarting the app doesn't help, so liveness must stay green. Readiness turns red, the pods get no traffic, and they are back as soon as the database is. `application.yml` sets this up by adding `db` to the readiness group only. The startup probe avoids plain `/actuator/health` for the same reason: that endpoint includes the database too.

<a id="37-route-the-way-in-from-outside"></a>
### <span style="color:hsl(342,80%,58%)">3.7 Route: the way in from outside</span>

A `Route` connects a host name to a Service. It is OpenShift's older and simpler relative of the Kubernetes `Ingress`. The difference in practice is who does the work: an `Ingress` does nothing until you install a controller such as Traefik, while OpenShift always has its HAProxy router running.

![An Ingress and its controller, a Route and its router](image/k8s-openshift-vs-k8s-2.png)

OpenShift accepts `Ingress` objects too and turns them into Routes.

[`route.yaml`](openshift/route.yaml) names no host, so OpenShift generates one from the Route, the Project and the cluster's domain. A Route also decides where TLS ends:

<img src="images/tables/README/route-the-way-in-from-outside.webp" width="700" alt="Table: Route: the way in from outside (edge (used here), reencrypt, passthrough)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: Route: the way in from outside -->
| TLS mode | The router | Use it when |
|---|---|---|
| `edge` (used here) | decrypts, then talks plain HTTP to the pod | the network inside the cluster is trusted |
| `reencrypt` | decrypts, then opens a new TLS connection to the pod | traffic must be encrypted everywhere |
| `passthrough` | forwards the encrypted bytes unread | the app must see the client's TLS itself, for example for mutual TLS |

</details>

<a id="38-security-what-a-pod-may-do-and-whom-it-may-call"></a>
### <span style="color:hsl(120,80%,58%)">3.8 Security: what a pod may do, and whom it may call</span>

**Security Context Constraints (SCC)** decide what a pod is allowed to be. OpenShift checks every new pod against them and also fills in what the pod left open. Under the default SCC, `restricted-v2`, a container:

- runs as a random, non-root user ID from a range that belongs to its Project;
- has no Linux capabilities and can't gain more privileges;
- has no access to the host's files, network or processes.

This is why some images from Docker Hub fail on OpenShift: they expect to run as root or as one fixed user. The random user always belongs to group 0, so the fix is to let group 0 write where the app must write. The [`Dockerfile`](Dockerfile) does that for `/app/logs`, and [`postgres.yaml`](openshift/postgres.yaml) uses a PostgreSQL image made for random user IDs. The Deployment sets no user ID of its own, because `restricted-v2` would refuse one outside the Project's range.

You never write "use this SCC" in the ordinary parts of a pod. An administrator grants an SCC to a ServiceAccount, and OpenShift picks from the SCCs that account may use. [`scc.yaml`](openshift/scc.yaml) shows a custom one for an image that insists on one user ID. This app doesn't need it.

The Kubernetes counterpart is Pod Security Admission. It can refuse a pod, but it never assigns a user ID, and out of the box it allows everything until you label a namespace.

**NetworkPolicy** decides whom a pod may talk to. It is a standard Kubernetes object, but somebody has to enforce it. OpenShift's network, OVN-Kubernetes, does so from the start. [`networkpolicy.yaml`](openshift/networkpolicy.yaml) allows the app exactly three things: requests from the router, connections to PostgreSQL, and DNS lookups.

The DNS rule holds a trap. The DNS Service listens on port 53, but a policy is checked against the *pod* behind the Service, and OpenShift's DNS pods listen on port **5353**. A rule for port 53, right on most other clusters, would leave the app unable to find its database.

<a id="39-templates-many-manifests-with-parameters"></a>
### <span style="color:hsl(257,80%,58%)">3.9 Templates: many manifests with parameters</span>

A `Template` is a list of objects with placeholders such as `${APP_NAME}`. `oc process` fills them in and prints ordinary manifests, which `oc apply` then creates. [`template.yaml`](openshift/template.yaml) does this for the whole pipeline: ImageStreams, BuildConfig, Deployment, Service and Route. The web console's catalog uses Templates too.

Templates only exist on OpenShift. For anything that should also run elsewhere, use **Helm** (packages with versions and upgrades) or **Kustomize** (patches on top of plain YAML, built into `kubectl apply -k`). Both work on OpenShift as they do everywhere.

<a id="310-operators-software-that-runs-software"></a>
### <span style="color:hsl(35,80%,58%)">3.10 Operators: software that runs software</span>

Some software needs more care than a Deployment gives: a database needs backups, upgrades and failover. An **Operator** is a program in the cluster that does this work. You create an object such as "a PostgreSQL cluster with three nodes", and the Operator makes it so and keeps it so.

OpenShift comes with the Operator Lifecycle Manager (OLM), which installs and upgrades Operators from a catalog, roughly as `apt` does for packages. On other clusters you can install OLM yourself, or manage each Operator by hand.

<a id="311-scaling-and-staying-available"></a>
### <span style="color:hsl(172,80%,58%)">3.11 Scaling and staying available</span>

Two more standard Kubernetes objects complete the setup:

- [`hpa.yaml`](openshift/hpa.yaml), a **HorizontalPodAutoscaler**, runs between 2 and 4 pods depending on CPU use. It ignores memory, because a JVM keeps the memory it once took: memory use would say "scale up" even when the app is idle.
- [`poddisruptionbudget.yaml`](openshift/poddisruptionbudget.yaml), a **PodDisruptionBudget**, keeps at least one pod running while a node is emptied. This matters on OpenShift, because a cluster upgrade restarts the nodes one after another.

The numbers depend on each other. The quota has to fit four pods, plus one extra during a rolling update, plus a build and PostgreSQL. If you raise the maximum in `hpa.yaml`, raise [`resourcequota.yaml`](openshift/resourcequota.yaml) too. Otherwise new pods are refused exactly when the load is highest.

---

<a id="4-how-openshift-compares"></a>
## <span style="color:hsl(310,80%,58%)">4. ⚖️ <a name="h-04-how-openshift-compares"><img src="images/icons/heading/README/04-how-openshift-compares.svg" height="36" align="middle" alt="How OpenShift compares"></a></span>

<a id="41-with-plain-kubernetes-and-amazon-eks"></a>
### <span style="color:hsl(87,80%,58%)">4.1 With plain Kubernetes and Amazon EKS</span>

The core is the same Kubernetes everywhere. What differs is what you get on top, and who chose it. In EKS, Amazon runs the Kubernetes control plane for you, and the rest comes from other AWS services.

<img src="images/tables/README/with-plain-kubernetes-and-amazon-eks.webp" width="783" alt="Table: With plain Kubernetes and Amazon EKS (Someone to run the control plane, Node operating system, Traffic from outside, Image builds, Image registry, Redeploy on a new image, Safe pod defaults, NetworkPolicy …)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: With plain Kubernetes and Amazon EKS -->
| You need | Plain Kubernetes | Amazon EKS | OpenShift |
|---|---|---|---|
| Someone to run the control plane | you | AWS | you, or Red Hat with the cloud provider (ROSA on AWS, ARO on Azure) |
| Node operating system | your choice | Amazon Linux or Bottlerocket | RHCOS, updated by the cluster |
| Traffic from outside | `Ingress` + a controller you install | AWS Load Balancer Controller, which creates AWS load balancers that you pay for | `Route` + built-in router, shared by all apps |
| Image builds | outside CI | CodeBuild, GitHub Actions, … | `BuildConfig`, or outside CI |
| Image registry | bring one | Amazon ECR | built in, or any other |
| Redeploy on a new image | CI or a GitOps tool (Argo CD, Flux) | the same | ImageStream trigger, or the same tools |
| Safe pod defaults | off until you label namespaces | off until you label namespaces | on (`restricted-v2`) |
| NetworkPolicy enforced | depends on the network plugin | off until you enable it in the AWS network plugin | yes |
| Pod addresses | depends on the network plugin | real addresses from your AWS network | internal to the cluster |
| Access to AWS services from a pod | store credentials yourself | IAM role per ServiceAccount (IRSA or Pod Identity) | on ROSA, also an IAM role per ServiceAccount |
| More nodes under load | Cluster Autoscaler | Karpenter or Cluster Autoscaler | Cluster Autoscaler with MachineAutoscaler |
| Web console | install one | AWS console | built in |
| Command line | `kubectl` | `kubectl` | `oc`, which also does everything `kubectl` does |
| Platform price | none | about $0.10 per cluster and hour (as of 2026) | Red Hat subscription; none with OKD |

</details>

**EKS** fits a team that is committed to AWS and wants little to operate. **OpenShift** fits when the same platform has to run on several clouds or in your own data centre, or when one vendor should support the whole stack.

Both have their lock-in. Leaving EKS means replacing AWS load balancers, IAM roles and ECR. Leaving OpenShift means replacing `Route`, `BuildConfig`, `ImageStream` and custom SCCs. This repo keeps that part small: the app, its Deployment and its Services are plain Kubernetes.

<a id="42-with-kubernetes-you-install-yourself-kops-kubeadm"></a>
### <span style="color:hsl(225,80%,58%)">4.2 With Kubernetes you install yourself (kOps, kubeadm)</span>

`kubeadm` sets up a Kubernetes cluster on machines you already have. `kOps` also creates the machines, mostly on AWS. In both cases your team owns the cluster from then on.

<img src="images/tables/README/with-kubernetes-you-install-yourself-kops-kubeadm.webp" width="700" alt="Table: With Kubernetes you install yourself (kOps, kubeadm) (Installation, Upgrades, Security defaults, Router, registry, monitoring, Support, Price)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: With Kubernetes you install yourself (kOps, kubeadm) -->
| | kOps or kubeadm | OpenShift |
|---|---|---|
| Installation | every detail is your choice | an installer that also creates the machines, or your own machines |
| Upgrades | your team plans and runs them | the Cluster Version Operator updates the platform and the nodes' operating system together |
| Security defaults | you set them up | on from the start |
| Router, registry, monitoring | you choose, install and connect them | built in (monitoring is Prometheus and Alertmanager); logging is an optional Operator |
| Support | community | Red Hat, for the whole stack |
| Price | only the machines | machines plus subscription |

</details>

This route fits a strong platform team that wants full control and no licence costs.

<a id="43-with-cloud-foundry"></a>
### <span style="color:hsl(2,80%,58%)">4.3 With Cloud Foundry</span>

Cloud Foundry (once Pivotal Cloud Foundry, now part of VMware Tanzu) starts from a different idea. You run `cf push` with your source or JAR; a *buildpack* recognises a Java app and makes it run. You never see a container image or a manifest full of Kubernetes objects.

<img src="images/tables/README/with-cloud-foundry.webp" width="700" alt="Table: With Cloud Foundry (You hand over, You describe, Runs on, Easy, Moves to another platform)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: With Cloud Foundry -->
| | Cloud Foundry | OpenShift |
|---|---|---|
| You hand over | an application | a container image, or source for S2I |
| You describe | a short `manifest.yml` | Deployment, Service, Route and more |
| Runs on | its own scheduler, Diego | Kubernetes |
| Easy | getting a standard app online | controlling every detail |
| Moves to another platform | the app does; the setup doesn't | image and most manifests run on any Kubernetes |

</details>

For a Spring developer who moves from Cloud Foundry, S2I is the familiar part: source in, running app out. The new part is describing the result yourself. That is what this repo's `Dockerfile` and `deployment.yaml` do.

<a id="44-which-one-when"></a>
### <span style="color:hsl(140,80%,58%)">4.4 Which one, when?</span>

<img src="images/tables/README/which-one-when.webp" width="700" alt="Table: Which one, when? (All in on AWS, little time for operations, The same platform on premises and on several clouds, A regulated industry that wants one supported, audited stack, A strong platform team, no …)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: Which one, when? -->
| Situation | Choose |
|---|---|
| All in on AWS, little time for operations | EKS |
| The same platform on premises and on several clouds | OpenShift |
| A regulated industry that wants one supported, audited stack | OpenShift |
| A strong platform team, no licence budget | kOps or kubeadm, or EKS |
| Leaving Cloud Foundry | OpenShift or EKS; both run standard containers |
| Learning Kubernetes | any of them: the core API is the same |

</details>

---

<a id="5-manifest-reference"></a>
## <span style="color:hsl(277,80%,58%)">5. 📦 <a name="h-05-manifest-reference"><img src="images/icons/heading/README/05-manifest-reference.svg" height="36" align="middle" alt="Manifest reference"></a></span>

Every file in [`openshift/`](openshift/) starts with a comment that says what it is and why it looks that way.

<img src="images/tables/README/manifest-reference.webp" width="701" alt="Table: Manifest reference (configmap.yaml, secret.yaml, postgres.yaml, service.yaml, route.yaml, imagestream.yaml, buildconfig-docker.yaml, deployment.yaml, imagestream-java-builder.yaml, buildconfig-s2i.yaml, …)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: Manifest reference -->
| File | Creates | OpenShift only? | Part of [2.2](#22-on-openshift)? | Explained in |
|---|---|:---:|:---:|---|
| `configmap.yaml` | ConfigMap: database address, Spring profile | | ✓ | the file |
| `secret.yaml` | Secret: database user and password (placeholders) | | ✓ | the file |
| `postgres.yaml` | PostgreSQL 16: storage claim + Deployment | | ✓ | [3.8](#38-security-what-a-pod-may-do-and-whom-it-may-call) |
| `service.yaml` | two Services: app and PostgreSQL | | ✓ | [1](#1-the-big-picture) |
| `route.yaml` | Route with edge TLS | yes | ✓ | [3.7](#37-route-the-way-in-from-outside) |
| `imagestream.yaml` | ImageStream for the app's image | yes | ✓ | [3.4](#34-buildconfig-and-imagestream-from-source-to-image) |
| `buildconfig-docker.yaml` | Docker-strategy build (Java 27) + ImageStream of its base image | yes | ✓ | [3.4](#34-buildconfig-and-imagestream-from-source-to-image) |
| `deployment.yaml` | the app | | ✓ | [3.5](#35-deployment-running-the-image), [3.6](#36-probes-is-this-pod-alive-and-is-it-ready) |
| `imagestream-java-builder.yaml` | ImageStream of the S2I builder image | yes | | [3.4](#34-buildconfig-and-imagestream-from-source-to-image) |
| `buildconfig-s2i.yaml` | S2I build (Java 25); needs the file above | yes | | [3.4](#34-buildconfig-and-imagestream-from-source-to-image) |
| `deploymentconfig.yaml` | the app, the old way; instead of `deployment.yaml` | yes | | [3.5](#35-deployment-running-the-image) |
| `template.yaml` | build, Deployment, Service and Route in one | yes | | [3.9](#39-templates-many-manifests-with-parameters) |
| `hpa.yaml` | autoscaling, 2 to 4 pods | | | [3.11](#311-scaling-and-staying-available) |
| `poddisruptionbudget.yaml` | at least one pod during node maintenance | | | [3.11](#311-scaling-and-staying-available) |
| `networkpolicy.yaml` | who may talk to the app, and whom it may call | | | [3.8](#38-security-what-a-pod-may-do-and-whom-it-may-call) |
| `resourcequota.yaml` | limits for the Project (cluster admin) | | | [3.3](#33-project-a-namespace-with-an-owner) |
| `limitrange.yaml` | limits per container (cluster admin) | | | [3.3](#33-project-a-namespace-with-an-owner) |
| `scc.yaml` | an example SCC, not needed (cluster admin) | yes | | [3.8](#38-security-what-a-pod-may-do-and-whom-it-may-call) |

</details>

---

<a id="6-oc-commands"></a>
## <span style="color:hsl(55,80%,50%)">6. 🔧 <a name="h-06-oc-commands"><img src="images/icons/heading/README/06-oc-commands.svg" height="36" align="middle" alt="oc commands"></a></span>

`oc` is `kubectl` plus the OpenShift commands.

<img src="images/tables/README/oc-commands.webp" width="685" alt="Table: Oc commands (oc login -u developer https://api.crc.testing:6443, oc project, oc new-project learning-openshift, oc apply -f openshift/.yaml, oc process -f openshift/template.yaml -p KEY=VALUE | oc apply -f -, …)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: Oc commands -->
| Command | What it does |
|---|---|
| `oc login -u developer https://api.crc.testing:6443` | log in to the local cluster |
| `oc project` | show the current Project |
| `oc new-project learning-openshift` | create a Project and switch to it |
| `oc apply -f openshift/<file>.yaml` | create or update what the file describes |
| `oc process -f openshift/template.yaml -p KEY=VALUE \| oc apply -f -` | fill in the Template and create its objects |
| **Builds** | |
| `oc get bc` / `oc get builds` | list BuildConfigs / single builds |
| `oc start-build learning-openshift-docker --follow` | start a Java 27 build and show its log |
| `oc start-build learning-openshift-s2i --follow` | start a Java 25 (S2I) build and show its log |
| `oc logs -f bc/learning-openshift-docker` | follow the latest build's log |
| `oc get is learning-openshift -o yaml` | show which image each tag points to |
| **Running app** | |
| `oc get pods` / `oc logs -f <pod>` | list pods / follow a pod's log |
| `oc exec -it <pod> -- sh` | open a shell in a pod |
| `oc get route learning-openshift -o jsonpath='{.spec.host}'` | print the public host name |
| `oc adm top pods` | CPU and memory use per pod |
| `oc rollout latest dc/learning-openshift-dc` | redeploy the DeploymentConfig |
| **When something is refused** | |
| `oc get events --sort-by=.lastTimestamp` | why a pod wasn't created or scheduled |
| `oc get pod <pod> -o yaml \| grep openshift.io/scc` | which SCC the pod got |
| `oc describe scc restricted-v2` | what the default SCC allows |
| `oc adm policy add-scc-to-user learning-openshift-fixed-uid-scc -z default` | grant the example SCC to a ServiceAccount (cluster admin) |

</details>

---

<a id="7-the-application"></a>
## <span style="color:hsl(192,80%,58%)">7. 📖 <a name="h-07-the-application"><img src="images/icons/heading/README/07-the-application.svg" height="36" align="middle" alt="The application"></a></span>

<a id="71-stack"></a>
### <span style="color:hsl(330,80%,58%)">7.1 Stack</span>

<img src="images/tables/README/stack.webp" width="700" alt="Table: Stack (Java, Spring Boot, Data, JSON, Metrics, Tests, Build)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: Stack -->
| | |
|---|---|
| Java | 27 (the S2I build uses 25) |
| Spring Boot | 4.1.2, through [super-pom](https://github.com/himnay/super-pom) 1.2.2 (as of Dec 2026) |
| Data | PostgreSQL 16, Spring Data JPA with Hibernate 7.4, Flyway 12.4 |
| JSON | Jackson 3 (package `tools.jackson`) |
| Metrics | Actuator with Micrometer; Prometheus reads `/actuator/prometheus` |
| Tests | JUnit 6, Mockito, AssertJ, Testcontainers |
| Build | Maven 3.9, or the wrapper `./mvnw` |

</details>

<a id="72-rest-api"></a>
### <span style="color:hsl(107,80%,58%)">7.2 REST API</span>

<img src="images/tables/README/rest-api.webp" width="700" alt="Table: REST API (POST, GET, GET, PUT, DELETE)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: REST API -->
| Method | Path | Success | Errors |
|---|---|---|---|
| POST | `/api/v1/books` | `201` with a `Location` header | `400` invalid, `409` isbn exists |
| GET | `/api/v1/books` | `200`, all books | |
| GET | `/api/v1/books/{id}` | `200` | `404` |
| PUT | `/api/v1/books/{id}` | `200`, replaces the whole book | `400`, `404`, `409` |
| DELETE | `/api/v1/books/{id}` | `204` | `404` |

</details>

```bash
BASE=http://localhost:8080/api/v1/books

# create, then read
curl -s -X POST "$BASE" -H "Content-Type: application/json" \
  -d '{"title":"Clean Architecture","author":"Robert C. Martin","isbn":"978-0134494166","price":34.99,"publishedYear":2017}'
curl -s "$BASE/1"
curl -s "$BASE"

# replace
curl -s -X PUT "$BASE/1" -H "Content-Type: application/json" \
  -d '{"title":"Clean Architecture (2nd)","author":"Robert C. Martin","isbn":"978-0134494166","price":39.99,"publishedYear":2018}'

# the same isbn again: 409
curl -s -X POST "$BASE" -H "Content-Type: application/json" \
  -d '{"title":"Dup","author":"X","isbn":"978-0134494166","price":9.99,"publishedYear":2020}'

# invalid body: 400
curl -s -X POST "$BASE" -H "Content-Type: application/json" \
  -d '{"title":"","author":"Robert C. Martin","isbn":"978-0134494167","price":9.99}'

# delete, then 404
curl -s -X DELETE "$BASE/1"
curl -s "$BASE/1"
```

`publishedYear` is optional and defaults to the current year.

Errors use the standard format for HTTP APIs, [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) ([`ProblemDetail`][ProblemDetail] in Spring). The invalid request above returns:

```json
{
  "detail": "Validation failed",
  "instance": "/api/v1/books",
  "status": 400,
  "title": "Invalid request body",
  "type": "https://learning-openshift/errors/validation",
  "errors": { "title": "title is required" }
}
```

The service looks up the isbn before it writes. Two simultaneous requests can both pass that check, so the database has a unique constraint as well, and a violation also becomes a `409`.

<a id="73-tests"></a>
### <span style="color:hsl(245,80%,58%)">7.3 Tests</span>

<img src="images/tables/README/tests.webp" width="700" alt="Table: Tests (BookServiceTest, BookControllerWebMvcTest, BookRepositoryDataJpaTest, OpenshiftApplicationTests, BookControllerIT, ActuatorIT)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: Tests -->
| Test | Checks | Loads | Runs with |
|---|---|---|---|
| `BookServiceTest` | the rules, with a fake repository | no Spring | `mvn test` |
| `BookControllerWebMvcTest` | status codes, JSON, validation, with a fake service | web layer ([`@WebMvcTest`][WebMvcTest]) | `mvn test` |
| `BookRepositoryDataJpaTest` | mapping, queries and unique constraint on real PostgreSQL | database layer ([`@DataJpaTest`][DataJpaTest]) | `mvn test` |
| `OpenshiftApplicationTests` | the whole application starts | everything ([`@SpringBootTest`][SpringBootTest]) | `mvn test` |
| `BookControllerIT` | a book's whole life, over HTTP and real PostgreSQL | everything | `mvn verify` |
| `ActuatorIT` | what the probes and `/actuator/info` answer | everything | `mvn verify` |

</details>

The last two names end in `IT` (integration test), which is why only `mvn verify` runs them. Testcontainers starts a real PostgreSQL for the tests that need one, so Docker has to be running. Tests in the same Maven step share one container.

`mvn verify` runs 28 tests (as of Dec 2026).

<a id="74-where-things-are"></a>
### <span style="color:hsl(22,80%,58%)">7.4 Where things are</span>

```text
learning-openshift/
├── pom.xml                  parent: super-pom, which imports learning-bom
├── docker-compose.postgres.yml PostgreSQL for local work, shared by all projects
├── docker-compose.yml       Splunk
├── Dockerfile               used by openshift/buildconfig-docker.yaml
├── openshift/               the manifests
└── src/
    ├── main/java/…          controller → service → repository, plus dto, model, exception
    ├── main/resources/      application.yml, logging, db/migration
    └── test/java/…
```

<a id="75-commands"></a>
### <span style="color:hsl(160,80%,58%)">7.5 Commands</span>

<img src="images/tables/README/commands.webp" width="700" alt="Table: Commands (mvn spring-boot:run, mvn verify, mvn verify -Psecurity-scan, mvn test -Pmutation-test, mvn dependency:tree, docker compose down, docker compose exec postgres psql -U admin -d postgres -c …)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: Commands -->
| Command | What it does |
|---|---|
| `mvn spring-boot:run` | run the app with the `local` profile |
| `mvn verify` | build and run all tests |
| `mvn verify -Psecurity-scan` | check dependencies for known vulnerabilities (OWASP) |
| `mvn test -Pmutation-test` | mutation testing with PIT |
| `mvn dependency:tree` | show all dependencies |
| `docker compose -f docker-compose.postgres.yml down` | stop PostgreSQL for all projects; the data stays in its volume |
| `docker exec shared-postgres psql -U admin -d postgres -c 'table openshift.flyway_schema_history'` | show the applied migrations |
| `docker build --build-context m2=$HOME/.m2/repository/com/org -t learning-openshift .` | build the image locally; the extra context supplies the parent POMs |

</details>

`/actuator/info` shows the build and, for a local build, the Git commit. In-cluster builds skip the Git part, because OpenShift hands them the source without its history.

---

<a id="8-troubleshooting"></a>
## <span style="color:hsl(297,80%,58%)">8. 🐛 <a name="h-08-troubleshooting"><img src="images/icons/heading/README/08-troubleshooting.svg" height="36" align="middle" alt="Troubleshooting"></a></span>

**On OpenShift**

- **`UnsupportedClassVersionError … class file version 71.0`:** the app was compiled for Java 27 and the image has an older JVM. Use the Docker build, which runs on Java 27, or the S2I build, which compiles for 25.
- **The build stops with `Non-resolvable parent POM`:** the cluster can't find `super-pom`. See [section 2.2](#22-on-openshift).
- **The app can't resolve the database's host name after you applied `networkpolicy.yaml`:** the DNS rule doesn't match your cluster. See [section 3.8](#38-security-what-a-pod-may-do-and-whom-it-may-call).
- **The Route answers 503 after you applied `networkpolicy.yaml`:** the router may run on the host network. The comment in that file names the label to use then.

**On your machine**

- **`git-commit-id-maven-plugin` fails with `Could not get HEAD Ref`:** the repository has no commit yet. Make one.
- **`@WebMvcTest` or `@DataJpaTest` can't be found:** Spring Boot 4 moved them into modules of their own, `spring-boot-webmvc-test`, `spring-boot-data-jpa-test` and `spring-boot-jdbc-test`, and into new packages.
- **`ObjectMapper` can't be found:** Spring Boot 4 uses Jackson 3, so the package is `tools.jackson.databind`, not `com.fasterxml.jackson.databind`.
- **An error response isn't the one from `GlobalExceptionHandler`:** Spring has a handler of its own for the same exceptions, enabled by `spring.mvc.problemdetails.enabled`. [`@Order(Ordered.HIGHEST_PRECEDENCE)`][Order] on ours makes it win.
- **Port 5432 is taken:** something other than the container `shared-postgres` uses it. `docker ps` shows whether it is an older container of one of the projects.

---

<a id="9-references"></a>
## <span style="color:hsl(75,80%,58%)">9. 🔗 <a name="h-09-references"><img src="images/icons/heading/README/09-references.svg" height="36" align="middle" alt="References"></a></span>

- [learning-k8s-openshift.md](https://github.com/himnay/learning/blob/main/learning-k8s-openshift.md), the wiki note on the same subject
- [super-pom](https://github.com/himnay/super-pom#readme) and [learning-bom](https://github.com/himnay/learning-bom#readme), the parent POMs

Read for the comparisons in [section 4](#4-how-openshift-compares):

- [OpenShift vs Kubernetes: The Complete 2026 Enterprise Comparison Guide](https://tasrieit.com/blog/openshift-vs-kubernetes-enterprise-comparison-guide)
- [Red Hat OpenShift vs Kubernetes: A Complete Comparison Guide](https://www.wallarm.com/cloud-native-products-101/kubernetes-vs-openshift-deployment-and-management)
- [OpenShift vs Kubernetes: What should you use to ship products in 2026?](https://northflank.com/blog/openshift-vs-kubernetes)
- [Pivotal Cloud Foundry vs Red Hat OpenShift comparison (PeerSpot)](https://www.peerspot.com/products/comparisons/pivotal-cloud-foundry_vs_red-hat-openshift)
- [Amazon AWS vs Pivotal Cloud Foundry vs Red Hat OpenShift (PeerSpot)](https://www.peerspot.com/products/comparisons/amazon-aws_vs_pivotal-cloud-foundry_vs_red-hat-openshift)
- [Kops vs EKS: Which Kubernetes Platform Should You Choose?](https://devtron.ai/blog/kops-vs-eks/)
- [Stay on kOps or Move to EKS? (Fairwinds)](https://www.fairwinds.com/blog/kops-or-eks-6-reasons-tech-leaders-switch)
- [AWS EKS vs Self-Managed Kubernetes: Enterprise Guide (2026)](https://diffstudy.com/aws-eks-vs-self-managed-kubernetes/)
- [Restrict Pod network traffic with Kubernetes network policies (Amazon EKS)](https://docs.aws.amazon.com/eks/latest/userguide/cni-network-policy-configure.html)

---

<a id="10-interview-talking-points"></a>
## <span style="color:hsl(212,80%,58%)">10. 💬 <a name="h-10-interview-talking-points"><img src="images/icons/heading/README/10-interview-talking-points.svg" height="36" align="middle" alt="Interview talking points"></a></span>

- **"Why does OpenShift have its own Route and DeploymentConfig if Kubernetes has Ingress and Deployment?"** OpenShift had them first. DeploymentConfig is now deprecated in favour of Deployment. Route stayed, because it is simpler for the common case and its router is always there.
- **"Which OpenShift concept has no real Kubernetes counterpart?"** Security Context Constraints. Pod Security Admission can refuse a pod, as an SCC can. But only an SCC also fills in the pod's settings, for example a user ID from the Project's own range.
- **"How would you explain BuildConfig and S2I to someone who only knows EKS?"** It is what you use CodeBuild or GitHub Actions for, but it runs inside the cluster as an ordinary object. With S2I you often need no Dockerfile, because the builder image already knows how to build your kind of project.
- **"When would you pick OpenShift over EKS, cost aside?"** When the same platform has to run on premises and on several clouds. EKS relies on AWS load balancers, AWS networking, IAM and ECR, and none of those exist elsewhere.
- **"What does a move away from Cloud Foundry really require?"** A different way of thinking, not just other YAML. You go from "here is my app, run it" to "here is an image, and this is the state I want". This repo's `Dockerfile` and `deployment.yaml` are that change in concrete form.

<!-- Library classes mentioned above, linked to their source at the versions this project builds with. -->

[DataJpaTest]: https://github.com/spring-projects/spring-boot/blob/v4.1.2/module/spring-boot-data-jpa-test/src/main/java/org/springframework/boot/data/jpa/test/autoconfigure/DataJpaTest.java
[Order]: https://github.com/spring-projects/spring-framework/blob/v7.0.10/spring-core/src/main/java/org/springframework/core/annotation/Order.java
[ProblemDetail]: https://github.com/spring-projects/spring-framework/blob/v7.0.10/spring-web/src/main/java/org/springframework/http/ProblemDetail.java
[SpringBootTest]: https://github.com/spring-projects/spring-boot/blob/v4.1.2/core/spring-boot-test/src/main/java/org/springframework/boot/test/context/SpringBootTest.java
[WebMvcTest]: https://github.com/spring-projects/spring-boot/blob/v4.1.2/module/spring-boot-webmvc-test/src/main/java/org/springframework/boot/webmvc/test/autoconfigure/WebMvcTest.java
