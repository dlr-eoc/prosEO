Example: Setting up a Single-Node Processing Facility
=====================================================

Assuming there is a MacOS, Windows or Linux machine available with sufficient RAM and disk capacity,
a single-node setup can be achieved for both the prosEO Control Instance and the prosEO Processing Facility.

Docker Desktop can be used on all operating systems (steps 1a and 7a). If it needs to be avoided due to licensing
issues, steps 1b and 7b are alternatively available.

Note that for the following to work the target machine must have unrestricted access to resources on the Internet.


## Step 1a: Using Docker Desktop

Download Docker Desktop from <https://www.docker.com/products/docker-desktop>.

Install and run Docker Desktop and activate Kubernetes as described here:
- For MacOS:
  1) Install and run: <https://docs.docker.com/desktop/install/mac-install/>
  2) Activate Kubernetes: <https://docs.docker.com/desktop/settings/mac/#kubernetes>
- For Windows:
  1) Install and run: <https://docs.docker.com/desktop/install/windows-install/>
  2) Activate Kubernetes: <https://docs.docker.com/desktop/settings/windows/#kubernetes>

*Caution:* Configurations and version numbers below are based on Docker Desktop for Mac 4.15.0-4.87.0 and Kubernetes 1.25.2-1.36.1. Newer (or older) versions may require modified approaches.

### 1. Prepare the storage directories

Choose a directory with sufficient free disk space on the host machine for prosEO data and shared storage.
Note that Docker Desktop imposes certain *restrictions on the location of the data:*
- On macOS, the directory must be located below any of the paths available for sharing *by default* (e. g. `/Users`),
  using other paths (e. g. `/opt`) does not work, even if they are declared as sharable in the Docker Desktop
  preferences.
- On Windows it appears that the paths to use are somewhat weird, see for example this discussion: 
  <https://stackoverflow.com/questions/54073794/kubernetes-persistent-volume-on-docker-desktop-windows>
  (However this has not been verified by the author of this documentation)

```
PROSEO_STORAGE_PATH=<some/storage/path>
mkdir -p ${PROSEO_STORAGE_PATH}/{proseo-shared-storage,registry-bind-mount}
export SHARED_STORAGE_PATH="${PROSEO_STORAGE_PATH}/proseo-shared-storage"
chmod 757 -R ${PROSEO_STORAGE_PATH}/proseo-shared-storage/
```

### 2. Create a local Docker registry

A local Docker registry is used to store the prosEO component images:

```
docker run -d \
    -p 5000:5000 \
    --restart always \
    -e STORAGE_DELETE_ENABLED=true \
    -v ${PROSEO_STORAGE_PATH}/registry-bind-mount:/var/lib/registry \
    --name registry \
    registry:3
```

### 3. Deploy a Headlamp Dashboard

Deploy and run Headlamp (applying the Headlamp default configuration, for more options see <https://headlamp.dev/docs/latest/>):
- Start the Headlamp service in Kubernetes:
  `kubectl apply -f https://raw.githubusercontent.com/kubernetes-sigs/headlamp/main/kubernetes-headlamp.yaml`
- Provide an access port for Headlamp, e. g. 8002 (but can be chosen freely taking into account the TCP ports defined later  for the prosEO services):
  `bash -c 'nohup kubectl port-forward -n kube-system service/headlamp 8002:80 2>&1 &'`
- Create a user with administrative privileges for the dashboard as per
  <https://github.com/kubernetes/dashboard/blob/master/docs/user/access-control/creating-sample-user.md> and (from Kubernetes 1.22)
  an associated secret as per 
  <https://kubernetes.io/docs/tasks/configure-pod-container/configure-service-account/#manually-create-a-long-lived-api-token-for-a-serviceaccount>,
  e. g. using the configuration file provided here: `kubectl apply -f kubernetes/kube-admin.yaml`
- Retrieve the secret token for this user: `kubectl describe secret/admin-user-secret --namespace kube-system`
- Access the Headlamp dashboard at <http://localhost:8002/> using the token retrieved above.


## Step 1b: Avoiding Docker Desktop, using Docker and Minikube

This section describes how to set up Docker and Minikube on a Linux machine to run prosEO as a single-node installation. Unlike the Docker Desktop approach described in Step 1a, this setup uses Docker Engine and Minikube with the Docker driver.
The following instructions are based on Ubuntu Linux. The target machine should have sufficient RAM, CPU capacity and disk space, as well as unrestricted access to Internet resources.

### 1. Install Docker Engine

Install Docker Engine and Docker Compose following the official instructions:
[https://docs.docker.com/engine/install/ubuntu/](https://docs.docker.com/engine/install/ubuntu/)

Ensure that Docker is running and available to the current user:

```
sudo systemctl enable docker
sudo systemctl start docker
sudo usermod -aG docker $USER
```
Note that the user must log out and log in again for the new group membership to take effect.

### 2. Install Minikube and kubectl

Install Minikube following the official Linux installation instructions:
[https://minikube.sigs.k8s.io/docs/start/](https://minikube.sigs.k8s.io/docs/start)

Install kubectl using the official instructions:
[https://kubernetes.io/docs/tasks/tools/install-kubectl-linux/](https://kubernetes.io/docs/tasks/tools/install-kubectl-linux)

Verify both installations:

```
minikube version
kubectl version --client
```

### 3. Prepare the storage directories

Choose a directory with sufficient free disk space on the host machine for Docker storage, prosEO data and shared storage:

```
PROSEO_STORAGE_PATH=<some/storage/path>
export SHARED_STORAGE_PATH="${PROSEO_STORAGE_PATH}/proseo-shared-storage"
mkdir -p ${PROSEO_STORAGE_PATH}/{docker-storage,proseo-shared-storage,registry-bind-mount}
chmod 757 -R ${PROSEO_STORAGE_PATH}/proseo-shared-storage/
```

The directories serve the following purposes:
- `docker-storage`: Docker Engine data directory.
- `proseo-shared-storage`: Shared storage accessible to the Kubernetes cluster and the prosEO services.
- `registry-bind-mount`: Persistent storage for the local Docker registry.

### 4. Create a local Docker registry

A local Docker registry is used to store the prosEO component images.

To use the registry accessible locally at `localhost:5000`, configure Docker Engine through `/etc/docker/daemon.json`:

```
sudo mkdir -p /etc/docker
[ -f "/etc/docker/daemon.json" ] && sudo mv /etc/docker/daemon.json /etc/docker/daemon.json.bak
sudo tee /etc/docker/daemon.json <<EOF
{
    "insecure-registries": [
        "localhost:5000"
    ],
    "data-root": "${PROSEO_STORAGE_PATH}/docker-storage"
}
EOF
```

Then, start the registry as a Docker container:

```
sudo systemctl restart docker.socket
sudo systemctl restart docker.service
sudo systemctl status docker.socket
sudo systemctl --no-pager status docker.service

docker run -d \
    -p 5000:5000 \
    --restart always \
    -e STORAGE_DELETE_ENABLED=true \
    -v ${PROSEO_STORAGE_PATH}/registry-bind-mount:/var/lib/registry \
    --name registry \
    registry:3
```

### 5. Start Minikube

Start Minikube using the Docker driver. The following example allocates 6 CPUs and 32 GB of memory and mounts the shared storage directory into the Kubernetes node.
Adjust the API server IP addresses and hostnames according to the target environment:

```
minikube start \
    --cpus 6 \
    --memory 32GB \
    --apiserver-ips=<MINIKUBE_API_SERVER_IP> \
    --apiserver-names=<API_SERVER_HOSTNAME> \
    --driver docker \
    --mount=true \
    --mount-string="${PROSEO_STORAGE_PATH}/proseo-shared-storage:/minikube-host" \
    --insecure-registry="host.minikube.internal:5000"
```
Note: insecure-registry only works for newly created clusters.

Wait until Minikube has started successfully:

```
minikube status
kubectl get nodes
```

### 6. Verify the installation

Check that Docker, the local registry and Minikube are operational:

```
docker ps
minikube status
kubectl get nodes
kubectl get pods -A
```

At this point, the Linux environment is prepared for the prosEO installation.


## Step 2: Create a Planner Account

For the Production Planner, an account with access to the Kubernetes API is required. The account must be able to read general
information about the Kubernetes cluster (health state, node list) and to fully manage jobs and pods (create, update, list, delete).
Adapt `planner-account.yaml` from `<project root>/deploy-single-node/kubernetes` as needed.

Create the account, role and role binding, and retrieve the authentication token for the new account:

```bash
kubectl apply -f <project root>/deploy-single-node/kubernetes/planner-account.yaml
kubectl describe secret/proseo-planner-secret
```


## Step 3: Build the prosEO Control Instance

First build prosEO from source code as described in `<project root>/README.md`. Thereafter, create specific images for your
environment using the Dockerfiles and `application.yml.template` files in `proseo-images/proseo-components/*`. Create files
named `application.yml` by copying from `application.yml.template` and adapt the following items:

- In all files: `spring.datasource.password`
- In `proseo-ingestor/application.yml` and `proseo-storage-mgr/application.yml`: `proseo.storageManager.secret`
  (must be the same in both files)
- In `proseo-planner/application.yml`: 
  - `proseo.wrapper.password` (must match the setting for the `wrapper` user in the mission configuration)
  - Select the Linux wrapper callback url if applicable (planner and ingestor section).
- In `proseo-planner`: create `kube_config` from `kube_config.template`, with the server set to either 
  `https://kubernetes.docker.internal:6443` or `https://minikube:8443` and the planner token from step 2.

Other parameters (esp. logging settings) may be changed as deemed suitable for the installation at hand.

When all `application.yml` files have been created, for each component a configured image (containing the update `application.yml`
file) must be created and pushed to the Docker registry to be used, e. g. localhost:5000:

```
export REGISTRY_URL=<your preferred prosEO repository>
export PROSEO_PLATFORM=<select according to your environment: linux/amd64 or linux/arm64>
export VERSION=<the prosEO version to install>

cd proseo-images/proseo-components

for component in proseo-* ; do
  cd $component

  COMPONENT_NAME=$(cat Dockerfile | grep FROM | awk '{gsub("localhost:5000/",""); split($0,a," "); print a[2]}')
  TAGGED_NAME=${REGISTRY_URL}/${COMPONENT_NAME}-proseo

  docker build -t ${TAGGED_NAME} --platform ${PROSEO_PLATFORM} .
  docker push ${TAGGED_NAME}

  cd -
done
```
The `proseo-images` directory may be populated with convenience scripts for these steps (see `proseo-images/README.md`).


## Step 4: Deploy the prosEO Control Instance

Create the prosEO Control Instance from a `docker-compose.yml` file from `proseo-images/docker-compose.yml.template`,
replacing the postgres password with the password chosen above. 
To run the Control Instance, issue the following commands directly from the `proseo-images` directory:

```
docker compose -p proseo up -d

# Linux only: Connect the Ingestor and Production Planner 
# containers to the Minikube network so they can communicate with
# the Kubernetes cluster.
docker network connect minikube \
    "$(docker compose -p proseo ps -q proseo-ingestor)"
docker network connect minikube \
    "$(docker compose -p proseo ps -q proseo-prodplanner)"
```

The `proseo-images` directory may be populated with convenience scripts for these steps (see `proseo-images/README.md`).

After starting the prosEO control instance an additional SQL script needs to be executed (from the command line):
```
docker exec -it proseo-proseo-db-1 su - postgres -c 'psql proseo </proseo/populate_mon_service_state.sql'
```


## Step 5: Install and Run the prosEO Command Line Interface

A build of prosEO will create the JAR file for the Command Line Interface in `<project root>/ui/cli/target`. A sample
`application.yml` file can be found at `<project root>/ui/cli/src/main/resources`. In this file the hostnames point to
`localhost`, which is where the Docker engine is presumably located.

Start the CLI with `java -jar proseo-ui-cli.jar`. On a newly created prosEO Control Instance
a default user `sysadm` (password `sysadm`) is provided.

To initialize the prosEO instance, run the following CLI commands:

```
login
# at the prompt enter the username and password as given above
password
# at the prompts enter and repeat the new password for the user
exit
```


## Step 6: Configure a prosEO Mission

You are now ready to configure your first mission. See `<project root>/samples/testdata` for
an example, which works with the prosEO Sample Processor. Test input data and processing orders
can be generated as described below using the script `deploy-single-node/ptm-config/create_data_local.sh` 
and `<project root>/samples/testdata/configure_proseo_test_mission.pl`. When on Linux, replace `localhost:5000` with 
`host.minikube.internal:5000` and skip creating the PVs, starting the storage manager and deploying headlamp.

Note that the data creation script deliberately creates an order set which does not result in a fully completed
processing (one job will remain in `RELEASED` state due to missing input, requiring generation
of an additional order to process from L0 to L2A/B data - this is left as an exercise to the reader ;-) ).


## Step 7a: Setup the Kubernetes Cluster with Docker Desktop

For the single-node installation we will use POSIX as the default file system, thereby
avoiding the overhead of running an S3 object storage provider. This does not place any functional constraints on prosEO,
since the S3 storage option is meant for externally provided installations only, where online storage
is expensive (a multi-TB USB-3 disk on a laptop is not).

This step requires configuring a "host path" file server to serve the common storage area
to both the Storage Manager and the Processing Engine. See step 1a.

Assuming a configuration as in the files given in the current (example) directory, the following commands must be issued
(also available as part of the script `ptm-config/create_data_local.sh`):

```sh
# Define actual path to storage area
export SHARED_STORAGE_PATH="${PROSEO_STORAGE_PATH}/proseo-shared-storage"

# Update the path in the Persistent Volume configuration
sed "s|%SHARED_STORAGE_PATH%|${SHARED_STORAGE_PATH}|" <nfs-pv.yaml.template >nfs-pv.yaml

# Create the Persistent Volumes
kubectl apply -f nfs-pv.yaml

# Create the export directories
mkdir -p ${SHARED_STORAGE_PATH}/proseodata ${SHARED_STORAGE_PATH}/transfer
```
Locate the file `storage-mgr-local.yaml` and edit the image reference (around line 20) to point
to your preferred prosEO repository, then create the Storage Manager:

```
kubectl apply -f storage-mgr-local.yaml
bash -c 'nohup kubectl port-forward service/storage-mgr-service 8080:3000 2>&1 &'
```
Note that the `kubectl port-forward` command needs to be repeated, whenever a new Storage Manager pod is created in Kubernetes.


## Step 7b: Setup the Kubernetes Cluster with Minikube

For Linux installations using Docker Engine and Minikube, the shared storage directory was mounted into the Minikube node in Step 1b at `/minikube-host`. This mount provides access to the host directory from Kubernetes without the Docker Desktop-specific path handling described above.

Use the same host storage directory configured in Step 1b:

```sh
# Define the shared storage directory on the host
export SHARED_STORAGE_PATH="${PROSEO_STORAGE_PATH}/proseo-shared-storage"

# Update the path in the Persistent Volume configuration
sed "s|%SHARED_STORAGE_PATH%|/minikube-host|" <./nfs-pv.yaml.template >./nfs-pv.yaml

# Create the Persistent Volumes
kubectl apply -f nfs-pv.yaml

# Create the directories used for prosEO data and file transfers
mkdir -p "${SHARED_STORAGE_PATH}/proseodata" "${SHARED_STORAGE_PATH}/transfer"
```

Locate the file `storage-mgr-local.yaml` and edit the image reference (around line 20) to point
to your preferred prosEO repository (e.g. `host.minikube.internal:5000/proseo-storage-mgr:latest`), then create the Storage Manager:

```
kubectl apply -f storage-mgr-local.yaml
```


## Step 8: Configure the prosEO Processing Facility

Unless the configuration script was used, create a JSON file `facility.json` describing the local processing facility.
If the script was used, update the facility urls according to the example below.

Docker Desktop:

```
{
  "name" : "localhost",
  "description" : "Docker Desktop",
  "processingEngineUrl" : "https://kubernetes.docker.internal:6443",
  "processingEngineToken" : "<authentication token from step 2>",
  "storageManagerUrl" : "http://kubernetes.docker.internal:8080/proseo/storage-mgr/v1",
  "localStorageManagerUrl" : "http://storage-mgr-service.default.svc.cluster.local:3000/proseo/storage-mgr/v0.1",
  "storageManagerUser" : "smuser",
  "storageManagerPassword" : "smpwd-but-that-would-be-way-too-short",
  "defaultStorageType" : "POSIX"
}
```

Docker Engine + Minikube:

```
{
  "name" : "localhost",
  "description" : "Minikube",
  "processingEngineUrl" : "https://minikube:8443",
  "processingEngineToken" : "<authentication token from step 2>",
  "storageManagerUrl" : "http://minikube:30001/proseo/storage-mgr/v1",
  "localStorageManagerUrl" : "http://storage-mgr-service.default.svc.cluster.local:3000/proseo/storage-mgr/v0.1",
  "storageManagerUser" : "smuser",
  "storageManagerPassword" : "smpwd-but-that-would-be-way-too-short",
  "defaultStorageType" : "POSIX"
}
```

On the prosEO CLI issue the following commands:

```
login PTM
# at the prompt enter your username and password
facility create --file=facility.json
# If the facility was already created using the configuration script, the authentication token must be updated:
facility update localhost processingEngineToken=<authentication token from step 2>
```
