> [!info]
> The following steps were executed on a fresh installed Ubuntu 26.04.1 VM. The VM deployed was using Oracle VirtualBox running on a DLR-Workstation. Resources given to the VM where 10 CPUs 10GB of RAM and 80GB storage capacity. This will need to be changed according to your system specifications. Be aware, that leaving the host system with little resource may also compromise the nominal functionality of the VM

# Update repositories and upgrade packages

```bash
sudo apt update && sudo apt upgrade -y
```

# Install Docker Engine 

- Follow installation process in https://docs.docker.com/engine/install/ubuntu/#install-using-the-repository

```bash
# Add Docker's official GPG key:
sudo apt update
sudo apt install ca-certificates curl -y
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
sudo chmod a+r /etc/apt/keyrings/docker.asc

# Add the repository to Apt sources:
sudo tee /etc/apt/sources.list.d/docker.sources <<EOF
Types: deb
URIs: https://download.docker.com/linux/ubuntu
Suites: $(. /etc/os-release && echo "${UBUNTU_CODENAME:-$VERSION_CODENAME}")
Components: stable
Architectures: $(dpkg --print-architecture)
Signed-By: /etc/apt/keyrings/docker.asc
EOF

sudo apt update

sudo apt install docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin -y
```

- Add user to docker group
```bash
sudo usermod -aG docker ${USER}
```
A terminal logout/login is needed. If User still cannot execute docker commands, then reboot the machine.

# Install Minikube

```bash
curl -LO https://github.com/kubernetes/minikube/releases/latest/download/minikube-linux-amd64
sudo install minikube-linux-amd64 /usr/local/bin/minikube && rm minikube-linux-amd64

# check version
minikube version
```

# Install Kubectl to interact with the minikube cluster

```bash
# download latest release
curl -LO "https://dl.k8s.io/release/$(curl -L -s https://dl.k8s.io/release/stable.txt)/bin/linux/amd64/kubectl"

# validate the binary (optional)
curl -LO "https://dl.k8s.io/release/$(curl -L -s https://dl.k8s.io/release/stable.txt)/bin/linux/amd64/kubectl.sha256"

echo "$(cat kubectl.sha256)  kubectl" | sha256sum --check

# install kubectl
sudo install -o root -g root -m 0755 kubectl /usr/local/bin/kubectl

# check version
kubectl version --client
```

# Prepare proseo storage directory

```bash
PROSEO_STORAGE_PATH=${HOME}/proseo-system

export SHARED_STORAGE_PATH

mkdir -p ${PROSEO_STORAGE_PATH}/{proseo-shared-storage,proseo-data}

```
# Create a docker registry

> [!attention]
> The next steps will modify the native docker configuration. On a fresh installation of docker engine, the configuration file (**daemon.json**) does not exist. Be aware that if the configuration file is existent (in path `/etc/docker/daemon.json`) the next steps will backup the existent one and create a new one.

- Check whether /etc/docker exists
```bash
DOCKER_DIR="/etc/docker" 
DAEMON_FILE="${DOCKER_DIR}/daemon.json" 
BACKUP_FILE="${DOCKER_DIR}/daemon.json.bak" 

if [ ! -d "${DOCKER_DIR}" ]; then
    echo "Creating directory ${DOCKER_DIR}..."
    sudo mkdir -p "${DOCKER_DIR}"
fi
```

- Check whether daemon.json exists. If yes create a backup.
```bash
if [ -f "${DAEMON_FILE}" ]; then
    echo "daemon.json already exists."

    # 3. Create a backup
    echo "Creating backup: ${BACKUP_FILE}"
    sudo mv "${DAEMON_FILE}" "${BACKUP_FILE}"
fi
```

- Create a `daemon.json` with provided configuration
```bash

sudo tee "${DAEMON_FILE}" > /dev/null <<EOF
{
    "insecure-registries": [
        "localhost:5000"
    ]
}
EOF
```

- Restart docker service and check its status
```bash
sudo systemctl restart docker.service
sudo systemctl --no-pager status docker.service
```

- Create registry
```bash
docker run -d -p 5000:5000 --restart always -e STORAGE_DELETE_ENABLED=true --name registry registry:3.1.4
```

# Start minikube cluster and bind insecure docker registry

```bash
minikube start --cpus 2 --memory 2GB --driver docker --mount=true  --mount-string="${PROSEO_STORAGE_PATH}/proseo-shared-storage:/minikube-host"  --insecure-registry="host.minikube.internal:5000"
```

- Check minikube cluster with kubectl
```bash
kubectl get nodes
kubectl get pods -A
```

- Check minikube ip
```bash
minikube ip
```

- Add minikube to local DNS
```bash
sudo sed -i '/host.minikube.internal/d' /etc/hosts
MINI_IP=$(minikube ip)
echo "${MINI_IP}    host.minikube.internal" | sudo tee -a /etc/hosts

```

- Check minikube mount
```bash
minikube ssh

# within the minikube shell execute
cd /minikube-host 
touch test.file 
exit

# back in the host machine, go to the `PROSEO_STORAGE_PATH`
cd ${PROSEO_STORAGE_PATH}/proseo-shared-storage
ls -la

# the test.file created within the minikube should then be seen also in the host machine (minikube mount directory)
```

- Check docker containers and images
```bash
docker ps -a
docker image ls -a
```

# Clone prosEO github repository

```bash
cd ${HOME}
git clone https://github.com/dlr-eoc/prosEO.git
```
# Setup dependencies

- Install open-jdk
```bash
sudo apt update 
sudo apt upgrade -y 
sudo apt install -y default-jdk 
java -version 
javac -version

```

- install maven
```bash
sudo apt update 
sudo apt install -y maven 
mvn -version


mkdir -p ${HOME}/.m2 
XML_SETTINGS=${HOME}/.m2/settings.xml 
tee "${XML_SETTINGS}" <<EOF
<settings>
  <profiles>
    <profile>
      <id>dev-local</id><!-- or any other id you prefer -->
      <activation>
        <activeByDefault>true</activeByDefault>
      </activation>
      <properties>
        <docker.registry>localhost:5000</docker.registry>
        <!-- Uncomment the following entry to create native images on Mac -->
        <!-- <project.build.platform>linux/arm64</project.build.platform> -->
        <nvdApiKey>XXXXXXX-XXXX-XXXX-XXXX-XXXXXXXXXXXX</nvdApiKey>
      </properties>
    </profile>
  </profiles>
</settings>
EOF

```

- install nodejs and npm
```bash
curl -fsSL https://deb.nodesource.com/setup_lts.x | sudo -E bash - 
sudo apt install -y nodejs 
node --version 
npm --version
npx --version

```

- install raml2html
```bash
sudo npm install -g raml2html
raml2html --help
```

# Build the prosEO Control Instance

- compile proseo services. This step might take several minutes (~ 20 min).
```bash
cd ${HOME}/prosEO
mvn clean install -Dmaven.test.skip=true
```

- configure proseo services
```bash
PROSEO_ROOT_PATH=${HOME}/prosEO

export PROSEO_ROOT_PATH

cd ${PROSEO_ROOT_PATH}/deploy-single-node/proseo-images

# create a new copy of the .env.template
cp .env.template .env
```

- Modify the variables in `.env` file. Use for it your favorite editor. 

> [!note]
> If nothing has been changed in the proseo services and all has been applied as from the github repository, the only variables that need to be changed in .env are PROSEO_OUTPUT_DATA_PATH and VERSION

```bash
# edit the needed variables
vi .env
```

- Export the variables to the environment
```bash
export $(cat .env | xargs)

cd ${PROSEO_ROOT_PATH}/deploy-single-node/proseo-images/proseo-components/

# copy kubernetes configuration to proseo-planner directory. Proseo-planner communicates with kubernetes api and the credentials are needed
cp ${HOME}/.kube/config ${PROSEO_ROOT_PATH}/deploy-single-node/proseo-images/proseo-components/proseo-planner/kube_config
```

- build proseo docker images
```bash
./build-components-linux.sh
```

- Start proseo service runing as docker container with docker-compose
```bash
cd ${PROSEO_ROOT_PATH}/deploy-single-node/proseo-images/

docker compose -f docker-compose-linux.yml -p proseo up -d
```

- After successful initialization (wait approx 1 min) join docker networks for communication with minikube cluster.
```bash
docker network connect minikube proseo-proseo-ingestor-1

docker network connect minikube proseo-proseo-prodplanner-1
```

- Fullfill requirements in proseo database
```bash
docker container exec proseo-proseo-db-1 psql -U postgres -d proseo -f /proseo/create_product_indices.sql

docker container exec proseo-proseo-db-1 psql -U postgres -d proseo -f /proseo/populate_mon_service_state.sql

docker container exec proseo-proseo-db-1 sed -i -e 's/max_connections = 100/max_connections = 200/' /var/lib/postgresql/data/postgresql.conf

# restart container database to make configuration changes effective
docker container restart proseo-proseo-db-1

```

# Create planner account

```bash
kubectl apply -f ${PROSEO_ROOT_PATH}/deploy-single-node/kubernetes/planner-account.yaml
kubectl describe secret proseo-planner-secret
```

# Configure test mission

```bash
cd ${PROSEO_ROOT_PATH}/samples/testdata/

cat > sysadm.cred << EOF
sysadm
sysadm
EOF

chmod 600 sysadm.cred

sed -i 's/localhost/host.minikube.internal/g' configure_proseo_test_mission.pl

./configure_proseo_test_mission.pl

java -jar ${PROSEO_ROOT_PATH}/ui/cli/target/proseo-ui-cli.jar < cli_script.txt 
```

# Deploy storage manager in minikube cluster

```bash
cd ${PROSEO_ROOT_PATH}/deploy-single-node/kubernetes

sed -i 's|localhost|host.minikube.internal|g' storage-mgr-local.yaml
# sed -i 's|mountPath: "/mnt|mountPath: "/proseo/transfer|g' storage-mgr-local.yaml

PROSEO_VERSION=2.2.0-proseo
export PROSEO_VERSION

./create-k8s-resources-linux.sh ${PROSEO_VERSION} ${PROSEO_STORAGE_PATH}/proseo-shared-storage

```

- Check pods are running and persistent volumes and claims have no errors
```bash
kubectl get pods
kubectl get persistentvolumes
kubectl get persistentvolumeclaims
```
# Ingest test data
```bash
cd ${PROSEO_ROOT_PATH}/deploy-single-node/ptm-config

cp ./create_data_local.sh ./create_data_local-linux.sh

sed -i '31,32s/^/# /' ./create_data_local-linux.sh
sed -i '40s/^/# /' ./create_data_local-linux.sh
sed -i '42s/^/# /' ./create_data_local-linux.sh
sed -i '45s/^/# /' ./create_data_local-linux.sh
sed -i '48s/^/# /' ./create_data_local-linux.sh
sed -i '142s/^/# /' ./create_data_local-linux.sh
sed -i '150,151s/^/# /' ./create_data_local-linux.sh
# sed -i 's|INGEST_MOUNT_POINT=/mnt|INGEST_MOUNT_POINT=/proseo/transfer|g' ./create_data_local-linux.sh
sed -i 's|processingEngineUrl": "https://kubernetes.docker.internal:6443|processingEngineUrl": "https://minikube:8443/|g' ./create_data_local-linux.sh
sed -i 's|storageManagerUrl": "http://kubernetes.docker.internal:8080/proseo/storage-mgr/v1|storageManagerUrl": "http://minikube:8080/proseo/storage-mgr/v1|g' ./create_data_local-linux.sh



./create_data_local-linux.sh ${PROSEO_VERSION} ${PROSEO_STORAGE_PATH}/proseo-shared-storage

TOKEN=$(kubectl get secret proseo-planner-secret -o jsonpath="{.data.token}" | base64 --decode)
sed -i "s/TBD/${TOKEN}/" testproducts/facility.json

cat > proseo.cred << EOF
proseo
prosEO.789
EOF

chmod 600 proseo.cred

cat cli_data_script.txt

java -jar ${PROSEO_ROOT_PATH}/ui/cli/target/proseo-ui-cli.jar  -iproseo.cred -mPTM < cli_data_script.txt

```


