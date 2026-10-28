# DevDeck — Roadmap

Painel pessoal de ferramentas de desenvolvimento para Android. Instalado via adb (sem Play Store), usa permissões
concedidas uma única vez pelo `pm grant` para mexer em configurações que um app comum não alcança.

```bash
adb shell pm grant com.leandro.devdeck android.permission.WRITE_SECURE_SETTINGS
adb shell pm grant com.leandro.devdeck android.permission.CHANGE_CONFIGURATION   # aba Idioma
adb shell pm grant com.leandro.devdeck android.permission.READ_LOGS              # aba Logcat
```

Legenda: ✅ feito · 🚧 em andamento · ⬜ pendente · 🔬 precisa de spike (viabilidade incerta)

---

## Fase 0 — Fundação ✅

- ✅ Projeto de um módulo: Kotlin + Compose, AGP 9.4.1, Gradle 9.8.2, `minSdk 28`, `compileSdk 37`
- ✅ Sem dependências além de AndroidX (Compose BOM, Material 3, Activity Compose)
- ✅ Ícone adaptativo (gradiente índigo → ciano, pílula de toggle) com versão monocromática para ícones temáticos
- ✅ Tema escuro com paleta própria

## Fase 1 — Proxy HTTP global 🚧

O motivo do app existir: ligar/desligar o proxy do Charles sem entrar nas configurações de Wi-Fi.

- ✅ Ler/escrever `Settings.Global.HTTP_PROXY` (desligar com `:0`, que funciona em todos os aparelhos)
- ✅ Bloco nas Configurações rápidas com estado e `ip:porta` no subtítulo
- ✅ Notificação fixa enquanto ativo, com ação "Desligar"
- ✅ Watchdog (serviço em primeiro plano, só enquanto o proxy está ligado): testa a cada 15 s e após troca da rede
  padrão; duas falhas seguidas desligam o proxy. Validado no razr 60 (Android 16): desligou em ~10 s
- ✅ Restaura notificação e watchdog após reiniciar
- ✅ Timer "Desligar após" (nunca / 15 min / 30 min / 1 h / 2 h): conta desde que o proxy liga (app, bloco ou
  notificação), mostra "Desliga às HH:mm" na tela e na notificação; o serviço verifica no ciclo de 15 s
- ✅ Tela principal: botão central, host/porta, presets (Charles 8888, Proxyman 9090, mitmproxy 8080)
- ✅ Sugestão do IP: preenche o host com o prefixo da sub-rede do aparelho (`192.168.0.`)
- ✅ Teste de alcance com latência
- ✅ Card com o comando `pm grant` e botão de copiar quando a permissão falta
- ✅ Botão "Adicionar bloco" (Android 13+), só enquanto o bloco não está no painel: o estado vem de
  `onTileAdded`/`onTileRemoved`, de `onStartListening` e da resposta ao pedido de adicionar. A lista do sistema
  (`sysui_qs_tiles`) só pode ser lida com `targetSdk` ≤ 33
- ⬜ Validar: tile ligando o proxy com o app em segundo plano (o serviço sobe?)
- ⬜ Validar no aparelho: Android 10, 13 e 15+

## Fase 2 — Toggles de sistema ✅

Mesma permissão `WRITE_SECURE_SETTINGS`. Validado no razr 60 (Android 16): cada toggle grava e o sistema aplica na hora.

- ✅ DNS privado (`private_dns_mode`): seletor Desativado / Automático (padrão de fábrica) / Provedor (só se houver
  um configurado). Importa para DNS Spoofing do proxy ou DNS local, não para o proxy HTTP (quem resolve o DNS é o proxy)
- ✅ Bloco de DNS privado: alterna entre desativado e o último modo usado
- ✅ Escala de animações: 0x / 0,5x / 1x / 5x (as três chaves de animação de uma vez)
- ✅ Data e hora automáticas (`AUTO_TIME`): o detector de hora do sistema aplica na hora; desligada, a data pode ser
  ajustada à mão para testar expiração e cache
- ✅ Manter tela ligada enquanto carrega (`STAY_ON_WHILE_PLUGGED_IN` = 7: AC, USB e sem fio)
- ✅ Depuração USB (`adb_enabled`) e sem fio (`adb_wifi_enabled`): desabilitadas com o aviso "Requer opções do desenvolvedor" quando elas
  estão desligadas (o adb desliga junto)
- ✅ Navegação inferior em pílula (aba ativa com ícone + nome): abas Proxy e Sistema. Cada fase nova entra como
  um item do `enum Tab`
- ✅ Aba Sistema em seções Rede / Depuração / Animações; os valores acompanham mudanças feitas fora do app (tile, adb)
- ❌ Não manter atividades: movido para o backlog (ver Decisões)
- ✅ Seção Tela: rotação automática / retrato fixo / paisagem fixa (`ACCELEROMETER_ROTATION` + `USER_ROTATION`,
  aplica na hora; apps que fixam a própria orientação continuam mandando)
- ✅ Seção Acessibilidade: texto em alto contraste e inversão de cores (`Settings.Secure`, aplicam na hora) e o tamanho
  da fonte
- ✅ Seção Atalhos: opções do desenvolvedor, Wi-Fi, data e hora, idioma do sistema, acessibilidade, exibição (onde
  fica o tema escuro)
- ✅ Bottom sheet da aba Idioma: botão "Informações" (tela do app no sistema: limpar dados, forçar parada, permissões)

## Fase 3 — Idioma e fonte ✅

Validado no razr 60 (Android 16).

- ✅ Aba "Idioma": idioma por app (Android 13+) sem mudar o idioma do sistema
  - `LocaleManager.setApplicationLocales(pacote, ...)` é `@SystemApi`, mas é acessível por reflexão com
    `CHANGE_CONFIGURATION` concedida via adb
  - `QUERY_ALL_PACKAGES` para enxergar os outros apps (visibilidade de pacotes do Android 11+)
  - Ler o idioma de outro app exige `READ_APP_SPECIFIC_LOCALES` (signature|installer, não concedível): a tela mostra o
    último valor definido pelo DevDeck
- ✅ Lista de apps com busca (os que já receberam idioma no topo, mais recente primeiro) e selo com o idioma definido; tocar abre bottom sheet com os
  idiomas e o botão para abrir o app. Lista lazy e carregada em segundo plano (sem jank ao abrir a aba)
- ✅ Idiomas da sheet: os que o app declara em `android:localeConfig` (a mesma lista da tela de idioma do sistema);
  sem declaração, presets pt-BR, es-MX, en-US. "Idioma do sistema" sempre primeiro
- ✅ Escala de fonte na aba Sistema: 0,85x / 1x / 1,3x / 2x (`Settings.System.FONT_SCALE`, basta
  `WRITE_SECURE_SETTINGS`)
- ⚠️ Apps que buscam textos de um servidor (por país, por exemplo) recebem o idioma (`[es_MX,pt_BR]` na
  configuração), mas só os textos de `strings.xml` mudam

## Fase 4 — Deep links ✅

Aba "Links". Validado no razr 60.

- ✅ Campo "Abrir URI" para testar qualquer link na hora (e salvar)
- ✅ Lista salva (nome, URI, pacote opcional), começa vazia
- ✅ `{nome}` na URI vira um campo pedido ao abrir (ex.: `app://item/{id}`); o último valor de cada campo é lembrado
- ✅ Pacote explícito no intent: abre no app certo sem perguntar qual usar (útil com várias versões do mesmo app instaladas)
- ✅ Adicionar, editar e excluir
- ✅ Backup: copiar/colar a lista em JSON pela área de transferência
- ✅ Importar de arquivo: botão "Carregar arquivo .json" (seletor do sistema) e DevDeck em "Abrir com"/"Compartilhar"
  para `application/json`; abre direto na aba Links
- ✅ Toda importação pergunta: Adicionar (mantém os atuais, sem repetir URI) ou Substituir

## Fase 5 — Logcat no aparelho ✅

Aba "Logcat". Validado no razr 60 (Android 16).

- ✅ `READ_LOGS` concedida via adb (`development`); o app roda o próprio `logcat -v threadtime`
- ✅ Filtros: app (`--uid`, que sobrevive a reinícios do app, ao contrário de `--pid`), nível mínimo V/D/I/W/E e texto
- ✅ Últimas 500 linhas ao abrir ou trocar filtro, depois segue ao vivo; cores por nível; até 3000 linhas na memória
- ✅ Pausar/retomar (rolagem automática só rodando), limpar a tela e compartilhar as linhas filtradas
- ✅ Leitura em lotes fora da thread principal; trocar de aba encerra o processo do `logcat`
- ⚠️ Android 13+: o sistema pede consentimento ("acesso único") na primeira leitura de cada sessão do app; trocar
  filtros não pede de novo
- ⚠️ O buffer é circular: um app parado há algum tempo pode não ter mais linhas

## Fase 6 — Layout adaptativo ✅

Seguindo o [layout do Material 3](https://m3.material.io/foundations/layout/layout-overview/overview): classes de
tamanho de janela (`material3-window-size-class`) e postura de dobráveis (`androidx.window`, `FoldingFeature`).
Validado no emulador Pixel 10 Pro Fold (aberto, fechado, livro e tabletop).

- ✅ Navegação: barra inferior em telas compactas; rail lateral (mesmas pílulas, com rótulo) com largura média ou
  expandida, ou altura compacta (celular em paisagem, tela externa de flip)
- ✅ Largura máxima do conteúdo em uma coluna (720dp), centralizado em telas largas
- ✅ Largura expandida: dois painéis no Proxy (botão | ajustes) e duas colunas no Sistema
- ✅ Tabletop (semiaberto com dobra horizontal): Proxy com o botão acima da dobra e os ajustes rolando abaixo; Logcat
  com os logs acima e os controles abaixo
- ✅ Livro (dobra vertical semiaberta ou que separa a tela): Proxy e colunas do Sistema divididos exatamente na dobra
- ✅ Timer com rótulos curtos (15m, 30m, 1h, 2h) para caber em painéis estreitos
- ✅ Validado no razr 60: paisagem (rail compacto + dois painéis / duas colunas) e semiaberto (tabletop)
- ✅ Rail compacto em altura curta: só o item selecionado mostra o rótulo, para os cinco itens caberem
- ⬜ Tela externa do razr (fechado): o sistema só abre apps liberados em Configurações → Tela externa → Apps;
  validar depois de liberar o DevDeck
- ⬜ Idioma, Links e Logcat em postura livro ainda usam uma coluna centralizada, que passa pela dobra

---

## Backlog (sem fase)

- 🔬 Modo demo da barra de status (screenshots limpos): exige conceder `DUMP` via adb
- 🔬 Não manter atividades: exige `SET_ALWAYS_FINISH` (concedível via adb) + `IActivityManager.setAlwaysFinish` por
  reflexão, que esbarra na restrição de APIs ocultas
- Descobrir o IP do Mac automaticamente (mDNS / broadcast)
- Proxy restrito a um SSID (exige permissão de localização; o watchdog já cobre o caso principal)
- iOS: perfil `.mobileconfig` com proxy por Wi-Fi

## Fora de escopo

- Interceptar requests no próprio app (MITM via VpnService): já existe Charles, PCAPdroid, HTTP Toolkit
- O que o Android já oferece como blocos de desenvolvedor: limites de layout, perfil de GPU, forçar RTL, sensores
  desligados
- Mostrar toques (`show_touches`): chave oculta de `Settings.System`; o sistema recusa a escrita mesmo com
  `WRITE_SECURE_SETTINGS` ("You cannot change private secure settings"). Testado no Android 16
- Exibir limites de layout: é a propriedade `debug.layout`, que só o shell/sistema pode alterar. Usar o bloco nativo
  de desenvolvedor
- Modo escuro: gravar `ui_night_mode` não tem efeito até reiniciar e `UiModeManager.setNightMode` exige
  `MODIFY_DAY_NIGHT_MODE` (não concedível). Usar o bloco nativo "Tema escuro" ou `adb shell cmd uimode night yes|no`
- Texto em negrito (`font_weight_adjustment`): grava, mas o sistema não aplica
- Impossível sem root: limpar dados/forçar parada de outro app, dados móveis, instalar certificado CA em silêncio

## Decisões

| Data | Decisão | Motivo |
| --- | --- | --- |
| 2026-10-27 | Proxy global, não por rede Wi-Fi | Android 10+ não deixa apps editarem redes que não criaram |
| 2026-10-27 | Distribuição via adb + `pm grant` | Uso pessoal; sem root, sem Device Owner |
| 2026-10-27 | ~~Watchdog com `registerNetworkCallback(PendingIntent)`~~ | Descartado: só dispara quando surge rede nova; fechar o Charles ou cair do Wi-Fi com 4G já ativo não gera evento |
| 2026-10-27 | Watchdog como serviço em primeiro plano (`specialUse`) com polling de 15 s | Cobre todos os casos; o serviço é dono da notificação que já existia |
| 2026-10-27 | Tema só escuro | Ferramenta de dev; o brilho do botão é o design |
| 2026-10-27 | Fora da fase 2: "Não manter atividades" | Gravar `always_finish_activities` não tem efeito até reiniciar: o ActivityManager só lê no boot (testado no Android 16) |
| 2026-10-27 | Idioma por app via reflexão em `setApplicationLocales(String, LocaleList)` | Funciona com `CHANGE_CONFIGURATION` (development); plano B (abrir a tela de idioma do app) não foi necessário |
| 2026-10-27 | Idioma exibido = último definido pelo DevDeck | Leitura exige permissão de instalador |
| 2026-10-27 | App genérico: nada de apps específicos no código (sem links pré-cadastrados nem apps favoritos) | Ferramenta para qualquer app; listas pessoais entram pelo "Colar JSON" |
| 2026-10-27 | Nome DevDeck | Cabe toggles, atalhos e ferramentas (deep links, logcat) |

## Riscos

- Esquecer o proxy ligado → sem internet nos apps. Mitigado pela notificação fixa + watchdog
- Proxy vale para qualquer rede (inclusive 4G) e sobrevive a reboot. Mitigado pelo watchdog
- Chaves ocultas de `Settings.Global` podem mudar entre versões do Android → validar a cada versão nova
