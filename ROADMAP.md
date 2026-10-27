# DevDeck — Roadmap

Painel pessoal de ferramentas de desenvolvimento para Android. Instalado via adb (sem Play Store), usa permissões
concedidas uma única vez pelo `pm grant` para mexer em configurações que um app comum não alcança.

```bash
adb shell pm grant com.leandro.devdeck android.permission.WRITE_SECURE_SETTINGS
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
- ✅ Tela principal: botão central, host/porta, presets (Charles 8888, Proxyman 9090, mitmproxy 8080)
- ✅ Sugestão do IP: preenche o host com o prefixo da sub-rede do aparelho (`192.168.0.`)
- ✅ Teste de alcance com latência
- ✅ Card com o comando `pm grant` e botão de copiar quando a permissão falta
- ✅ Botão "Adicionar bloco" (Android 13+)
- ⬜ Validar: tile ligando o proxy com o app em segundo plano (o serviço sobe?)
- ⬜ Validar no aparelho: Android 10, 13 e 15+

## Fase 2 — Toggles de sistema ✅

Mesma permissão `WRITE_SECURE_SETTINGS`. Validado no razr 60 (Android 16): cada toggle grava e o sistema aplica na hora.

- ✅ DNS privado (`private_dns_mode`): seletor Desativado / Automático (padrão de fábrica) / Provedor (só se houver
  um configurado). Importa para DNS Spoofing do proxy ou DNS local, não para o proxy HTTP (quem resolve o DNS é o proxy)
- ✅ Bloco de DNS privado: alterna entre desativado e o último modo usado
- ✅ Escala de animações: 0x / 0,5x / 1x / 5x (as três chaves de animação de uma vez)
- ✅ Manter tela ligada enquanto carrega (`STAY_ON_WHILE_PLUGGED_IN` = 7: AC, USB e sem fio)
- ✅ Depuração sem fio (`adb_wifi_enabled`)
- ✅ Navegação inferior em pílula (aba ativa com ícone + nome): abas Proxy e Sistema. Cada fase nova entra como
  um item do `enum Tab`
- ✅ Aba Sistema em seções Rede / Depuração / Animações; os valores acompanham mudanças feitas fora do app (tile, adb)
- ❌ Não manter atividades: movido para o backlog (ver Decisões)

## Fase 3 — Idioma e fonte ⬜

Nova aba "Idioma".

- 🔬 Idioma por app (Android 13+): `LocaleManager.setApplicationLocales(pacote, ...)` é `@SystemApi` e exige
  `CHANGE_CONFIGURATION`. Spike: testar se é acessível. Plano B: abrir `Settings.ACTION_APP_LOCALE_SETTINGS`
  direto no app alvo (API pública)
- ⬜ Presets de idioma: pt-BR, es-MX, en
- ⬜ Escala de fonte: 0,85 / 1,0 / 1,3 / 2,0 (`Settings.System.FONT_SCALE`)

## Fase 4 — Deep links ⬜

Nova aba "Links".

- ⬜ Lista salva de deep links (nome + URI + pacote alvo opcional)
- ⬜ Disparar com um toque, importar/exportar a lista em JSON

## Fase 5 — Logcat no aparelho ⬜

Nova aba "Logcat".

- ⬜ Permissão `READ_LOGS` via `pm grant`
- ⬜ Visualizador filtrado por pacote e nível, com busca e compartilhar

---

## Backlog (sem fase)

- 🔬 Não manter atividades: exige `SET_ALWAYS_FINISH` (concedível via adb) + `IActivityManager.setAlwaysFinish` por
  reflexão, que esbarra na restrição de APIs ocultas
- Descobrir o IP do Mac automaticamente (mDNS / broadcast)
- Proxy restrito a um SSID (exige permissão de localização; o watchdog já cobre o caso principal)
- Desligar o proxy por tempo (timer)
- iOS: perfil `.mobileconfig` com proxy por Wi-Fi

## Fora de escopo

- Interceptar requests no próprio app (MITM via VpnService): já existe Charles, PCAPdroid, HTTP Toolkit
- O que o Android já oferece como blocos de desenvolvedor: limites de layout, perfil de GPU, forçar RTL, sensores
  desligados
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
| 2026-10-27 | Nome DevDeck | Cabe toggles, atalhos e ferramentas (deep links, logcat) |

## Riscos

- Esquecer o proxy ligado → sem internet nos apps. Mitigado pela notificação fixa + watchdog
- Proxy vale para qualquer rede (inclusive 4G) e sobrevive a reboot. Mitigado pelo watchdog
- Chaves ocultas de `Settings.Global` podem mudar entre versões do Android → validar a cada versão nova
