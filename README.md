# Guardian

Gateway de integração entre centrais de alarme Intelbras e o Home Assistant, desenvolvido em Java e Spring Boot.

O Guardian realiza a comunicação com a central pela rede local, monitora os eventos e estados do sistema de alarme e disponibiliza seus controles por meio do protocolo MQTT. A integração com o Home Assistant é feita automaticamente através do MQTT Discovery.

## Funcionalidades

- Monitoramento de eventos de abertura dos sensores.
- Consulta do estado geral do alarme.
- Ativação e desativação do alarme, de forma geral ou por partição.
- Controle das partições A e B.
- Modo silencioso para habilitar ou desabilitar os bipes de ativação e desativação.
- Identificação das zonas anuladas entre as zonas configuradas.
- Monitoramento de sirene, falha de energia, bateria baixa e falha de comunicação.
- Descoberta automática de dispositivos e entidades no Home Assistant.
- Reconexão automática ao broker MQTT e sincronização do estado após o restabelecimento da comunicação.
- Geração automática de credenciais MQTT na instalação via Docker Compose.

## Compatibilidade

| Equipamento | Firmware validado |
| --- | --- |
| Intelbras AMT 2018 E/EG | 7.6 |

A comunicação com a central é realizada via TCP pela rede local, utilizando a porta `9009` por padrão.

O monitoramento de sensores utiliza consultas periódicas com intervalo padrão de 250 ms. A latência efetiva e a detecção de transições dependem da resposta da central e do comportamento de cada sensor.

## Tecnologias

| Tecnologia | Finalidade |
| --- | --- |
| Java 21 | Linguagem e ambiente de execução |
| Spring Boot | Configuração e gerenciamento da aplicação |
| Maven | Gerenciamento de dependências e build |
| HiveMQ MQTT Client | Comunicação com o broker MQTT |
| Eclipse Mosquitto | Broker MQTT |
| Docker e Docker Compose | Empacotamento e execução dos serviços |
| Home Assistant | Interface de monitoramento, controle e automação |

## Arquitetura

O projeto segue os princípios da Clean Architecture, separando as regras de negócio dos detalhes da comunicação com a central e do protocolo MQTT.

```mermaid
flowchart LR
    A["Central Intelbras AMT 2018 E/EG"] <-->|TCP| B["Guardian"]
    B <-->|MQTT| C["Eclipse Mosquitto"]
    C <-->|MQTT Discovery, estados e comandos| D["Home Assistant"]
```

A aplicação é organizada em três camadas:

- **Domain:** modelos, estados e regras do domínio de alarmes.
- **Application:** casos de uso e portas de comunicação.
- **Infrastructure:** adaptadores Intelbras e MQTT, configuração e integração com serviços externos.

O Guardian opera como um serviço em segundo plano. A interface de controle é disponibilizada pelo Home Assistant; não é necessário expor uma interface HTTP da aplicação.

## Pré-requisitos

- Docker e Docker Compose instalados no servidor.
- Central Intelbras compatível, conectada à rede local.
- Endereço IP e senha de usuário autorizada da central.
- Senha de programação da central, caso seja utilizado o modo silencioso.
- Home Assistant com acesso ao broker MQTT na rede local.

## Instalação

### 1. Configure o ambiente

Na raiz do projeto, crie o arquivo de configuração a partir do modelo fornecido:

```bash
cp .env-example .env
```

Edite o arquivo `.env` e preencha os parâmetros da sua instalação.

| Variável | Descrição | Valor padrão ou exemplo |
| --- | --- | --- |
| `INTELBRAS_HOST` | Endereço IP da central | IP da central |
| `INTELBRAS_PORT` | Porta TCP da central | `9009` |
| `INTELBRAS_USER_PASSWORD` | Senha de usuário autorizada | Obrigatório |
| `INTELBRAS_POLL_INTERVAL_MS` | Intervalo de monitoramento em milissegundos | `250` |
| `INTELBRAS_PROGRAMMING_PASSWORD` | Senha de programação para o modo silencioso | Obrigatória para esse recurso |
| `MQTT_ENABLED` | Habilita a integração MQTT | `true` |
| `MQTT_CONTROL_ENABLED` | Habilita o controle remoto pelo MQTT | `false` |
| `MQTT_SILENT_MODE_ENABLED` | Habilita o controle do modo silencioso | `false` |
| `MQTT_DISCOVERY_ZONES` | Zonas que devem aparecer no Home Assistant | `26,30` |
| `MQTT_HOST` | Endereço do broker para execução direta da aplicação | `127.0.0.1` |
| `MQTT_BIND_IP` | Endereço IPv4 do servidor onde o broker será publicado | IP do servidor na rede local |
| `MQTT_PORT` | Porta de comunicação MQTT | `1883` |
| `MQTT_CLIENT_ID` | Identificador do cliente MQTT | `guardian` |
| `MQTT_USERNAME` | Usuário MQTT do Guardian | `guardian` |
| `MQTT_PASSWORD` | Senha MQTT da aplicação | Gerada automaticamente no Docker |
| `MQTT_TLS_ENABLED` | Indica o uso de TLS na conexão MQTT | `false` |
| `GUARDIAN_ADMIN_PIN` | Parâmetro de configuração administrativa do Guardian | Vazio |

Na instalação via Docker Compose, o Guardian utiliza o broker interno `mosquitto` e recebe a senha MQTT gerada pelo inicializador. Não é necessário preencher manualmente `MQTT_PASSWORD` para essa instalação. Parâmetros internos de conexão definidos pelo Compose prevalecem sobre os valores da execução direta.

### 2. Configure as zonas e os controles

Informe somente as zonas que deseja disponibilizar no Home Assistant, separadas por vírgulas:

```dotenv
MQTT_DISCOVERY_ZONES=25,26,27,28,29,30
```

Também é possível utilizar `all` para selecionar todas as zonas suportadas pelo modelo (1 a 18 e 25 a 48). Para exibir somente os sensores instalados, prefira informar explicitamente suas zonas. A seleção de zonas afeta a integração; não configura nem anula zonas na central.

Os controles ficam desabilitados por padrão. Para habilitar o arme e desarme pelo Home Assistant, configure:

```dotenv
MQTT_CONTROL_ENABLED=true
```

Para disponibilizar também o modo silencioso:

```dotenv
MQTT_SILENT_MODE_ENABLED=true
```

O modo silencioso depende do controle MQTT habilitado e da senha de programação da central. As permissões correspondentes de publicação de comandos para o usuário `homeassistant` devem estar autorizadas no arquivo `config/acl`.

### 3. Inicie os serviços

```bash
docker compose up -d --build
```

O Docker Compose inicializará os seguintes serviços:

| Serviço | Responsabilidade |
| --- | --- |
| `mqtt-init` | Geração das credenciais MQTT e preparação das permissões |
| `mosquitto` | Broker MQTT responsável pela troca de mensagens |
| `guardian` | Comunicação com a central e integração com o Home Assistant |

O serviço `mqtt-init` executa apenas a inicialização e deve finalizar com código de saída zero.

## Integração com o Home Assistant

### 1. Obtenha a senha do usuário Home Assistant

Após a inicialização dos serviços, execute localmente:

```bash
docker compose run --rm --no-deps --entrypoint cat mqtt-init /ha-secrets/mqtt-password
```

A senha será exibida no terminal. Armazene-a de forma segura.

### 2. Configure a integração MQTT

No Home Assistant, adicione a integração MQTT ou reconfigure a integração existente com os dados abaixo:

| Campo | Configuração |
| --- | --- |
| Broker | IP do servidor definido em `MQTT_BIND_IP` |
| Porta | `1883` |
| Usuário | `homeassistant` |
| Senha | Senha gerada no passo anterior |
| MQTT Discovery | Habilitado |

### 3. Utilize o Guardian

O dispositivo **Guardian** e suas entidades deverão ser reconhecidos automaticamente pelo MQTT Discovery, de acordo com as funcionalidades habilitadas e as zonas selecionadas.

Os nomes amigáveis dos sensores podem ser definidos no próprio Home Assistant.

Os sensores que publicam eventos de abertura podem ser utilizados em automações, sem a necessidade de criar manualmente entidades MQTT.

### Modo silencioso

| Estado | Comportamento |
| --- | --- |
| Ligado | Desabilita os bipes da sirene durante o arme e o desarme |
| Desligado | Habilita os bipes da sirene durante o arme e o desarme |

O recurso modifica a configuração dos bipes de confirmação da central e não tem como finalidade inibir a sirene durante disparos de alarme. O acesso à programação pode gerar notificações de configuração no aplicativo oficial da Intelbras.

## Segurança

- O broker MQTT utiliza autenticação e permissões de acesso por usuário.
- Guardian e Home Assistant utilizam credenciais separadas.
- As permissões MQTT são definidas no arquivo `config/acl`, permitindo limitar os tópicos de leitura e publicação de cada usuário.
- O controle remoto exige habilitação explícita e autorização dos tópicos de comando correspondentes.
- As mensagens de comando de alarme retidas são ignoradas; os estados são confirmados pela central antes da atualização da interface.
- Mantenha os arquivos de ambiente reais, senhas e capturas de tráfego fora do versionamento.
- Mantenha o broker e a central restritos à rede local. Na configuração padrão, MQTT utiliza a porta 1883 sem TLS, portanto não exponha essa porta diretamente à Internet.
- Preserve os volumes persistentes do Mosquitto e das credenciais. A remoção desses volumes elimina os dados armazenados e pode exigir a reconfiguração da senha MQTT no Home Assistant.

O Guardian é uma integração complementar ao sistema de alarme. O projeto não substitui a central, seus dispositivos de segurança ou os procedimentos de instalação e manutenção do fabricante.

---

**Guardian** — Integração local de centrais de alarme Intelbras com o Home Assistant.
