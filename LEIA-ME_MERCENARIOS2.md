# Mercenários 2 – Port Android (Dev Alway-l)

**Port por camada de compatibilidade · Fork do Winlator.**

O app roda a versão original de PC do **Mercenaries 2: World in Flames**, sem modificar
o jogo, traduzindo tudo em tempo real:

- **Box64** traduz o processador (x86 → ARM64)
- **Wine** traduz o Windows para Linux/Android
- **DXVK** traduz o DirectX 9 para Vulkan

Não é uma recompilação do jogo (recomp). O app é um fork do
[Winlator](https://github.com/brunodev85/winlator) (brunodev85, LGPL 2.1), com tela,
controles e configurações próprias para este jogo.

O APK **não contém nenhum arquivo do jogo**: é preciso ter uma cópia própria.
Projeto de fã, sem afiliação com a Electronic Arts ou a Pandemic Studios.

## Créditos

| Projeto | Autor | Licença |
|---|---|---|
| [Winlator](https://github.com/brunodev85/winlator) (base do app, Vortek, Gladio) | brunodev85 | LGPL 2.1 |
| [Wine](https://www.winehq.org/) e VKD3D | The Wine Project | LGPL 2.1+ |
| [Box64](https://github.com/ptitSeb/box64) | ptitSeb e colaboradores | MIT |
| [DXVK](https://github.com/doitsujin/dxvk) (1.10.3, 2.4.1, 2.6.1, 3.1.1) | Philip Rebohle e colaboradores | zlib/libpng |
| [Mesa](https://www.mesa3d.org/) (Turnip, Zink, VirGL) | Mesa | MIT |
| [CNC DDraw](https://github.com/FunkyFr3sh/cnc-ddraw) | FunkyFr3sh | MIT |
| GLIBC (patches do [Termux Pacman](https://github.com/termux-pacman/glibc-packages)), PulseAudio, ALSA, FluidSynth | vários | LGPL 2.1+ |

**Baixados pelo jogador, fora do APK:**
- Drivers Turnip de [StevenMXZ](https://github.com/StevenMXZ/freedreno_turnip-CI), [K11MCH1](https://github.com/K11MCH1/AdrenoToolsDrivers), [whitebelyash](https://github.com/whitebelyash/freedreno_turnip-CI) e [MrPurple666](https://github.com/MrPurple666/purple-turnip).
- A `Lossless.dll` do Lossless Scaling (THS), que é de cada jogador e nunca é distribuída.

**Referências:**
- [GameNative](https://github.com/utkarshdalal/GameNative) (frame gen no Android)
- [Daedalus Emulator / erickmendes22](https://github.com/erickmendes22/gow3_android_daedalus_fork) (tela de drivers)
- [lsfg-vk](https://lsfg-vk.dev)
- [PCGamingWiki](https://www.pcgamingwiki.com/wiki/Mercenaries_2:_World_in_Flames)

A lista completa também aparece no app: **Configurações → Créditos e licenças**, ou tocando
nos créditos da tela inicial.

**Código-fonte:** por usar componentes LGPL, publique este projeto (por exemplo no GitHub)
junto com o APK sempre que distribuí-lo.

---

## O que foi mudado em relação ao Winlator

| O quê | Onde |
|---|---|
| Pacote próprio `com.arise.dt` (instala ao lado do Winlator sem conflito) | `app/build.gradle` |
| Caminhos `/data/data/com.winlator` → `/data/data/com.arise.dt` no código e dentro dos pacotes do sistema (rootfs, box64, drivers) | `app/src/main/...` e `assets/*.tzst` |
| Nova tela inicial (escolher pasta → jogar) e ícone próprio | `MercsLauncherActivity.java`, `res/mipmap-*` |
| Tela de Configurações com o essencial (resolução, driver, DXVK, FPS, Box64, áudio) | `M2SettingsActivity.java` |
| DirectX 9 (d3dx9), VC++ 2005/2010 **x86**, XAudio e DirectSound ligados automaticamente | `MercsLauncherActivity.java` (`M2_WINCOMPONENTS`) |
| `xinput1_3=b` para o controle por toque/Bluetooth funcionar (a pasta do jogo traz um xinput1_3.dll próprio) | `M2_ENV_VARS` |
| Perfil de controles por toque "Mercenarios 2" (gamepad virtual estilo Xbox) | `assets/inputcontrols/profiles/controls-5.icp` |
| Nome do app "Mercenários 2" | `res/values*/strings.xml` |
| A interface completa do Winlator continua em Configurações → *Modo técnico* | `AndroidManifest.xml` |

---

## Passo 1 – Compilar o APK no PC (Windows)

1. Instale o **Android Studio** (developer.android.com/studio).
2. Extraia este zip numa pasta sem acentos, por exemplo `D:\Projetos\M2Port`.
3. No Android Studio: **File → Open** e escolha a pasta `M2Port`.
4. Espere o *Gradle Sync* terminar. Se ele pedir para instalar **NDK 24.0.8215888**
   ou **CMake 3.22.1**, clique no link azul da mensagem para instalar.
   (Ou: **Tools → SDK Manager → SDK Tools**, marque *Show Package Details*,
   e instale NDK 24.0.8215888 e CMake 3.22.1.)
5. Menu **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.
6. Quando terminar, clique em **locate**. O arquivo é
   `app\build\outputs\apk\debug\app-debug.apk`.

## Passo 2 – Levar o jogo para o celular

1. Ligue o celular no PC pelo cabo USB (modo *Transferência de arquivos*).
2. Copie a pasta inteira do jogo instalado (a que tem `Mercenaries2.exe` e a pasta `data`)
   para o **armazenamento interno**, por exemplo:
   `Armazenamento interno\Download\Mercenaries2`
   - Evite cartão SD: o jogo grava o `Mercs2.ini` dentro da própria pasta.
3. Copie também o `app-debug.apk` e instale no celular.

## Passo 3 – Primeira execução

1. Abra **Mercenários 2** e aceite a permissão de arquivos.
2. Espere a instalação dos arquivos do sistema (só na 1ª vez, alguns minutos).
3. Toque em **Escolher pasta do jogo** → selecione a pasta `Mercenaries2` → **Usar esta pasta**.
4. Toque em **▶ Jogar**. Na 1ª vez ele instala DirectX/VC++ no Wine e abre o jogo.

Opcional: **Instalar VC++ da pasta _Redist** roda o `vcredist_x86.exe` que vem com o jogo.
Não é obrigatório: o app já traz o VC++ 2005/2010 x86. O `dxwebsetup.exe` não funciona
no celular (precisa da internet do Windows), mas o DirectX 9 já vem no app e o jogo também
traz os `d3dx9_*.dll` na própria pasta.

---

## Controles

- **Esquerda:** analógico (andar), LB, LT, D-pad (menu de apoio).
- **Direita:** arraste no meio-direito da tela para mover a câmera; A/B/X/Y, RB, RT (dois botões RT:
  um no ombro e um perto do polegar).
- **Centro embaixo:** Back e Start; LS/RS (clique dos analógicos).
- O jogo mostra os ícones do controle de Xbox, então as letras na tela batem com o que aparece no jogo.
- Para mudar posição ou tamanho dos botões: **Editar controles de toque** na tela inicial.
- Controle Bluetooth (Xbox, PS, genéricos) funciona direto.

## Se algo der errado

| Problema | Tente |
|---|---|
| Tela preta / fecha ao abrir | Configurações → Box64 → **Estabilidade** |
| Gráficos quebrados | Configurações → DirectX → **DXVK 1.10.3** |
| Lento | Configurações → Resolução 960×540 e limite de 30 FPS |
| Áudio picotando | Configurações → Áudio → **PulseAudio** |
| Ver erros | Configurações → Modo técnico → Settings → ativar logs do Wine/Box64 |

## Requisitos do celular

- Android 8+ 64 bits (arm64). Melhor com GPU **Adreno** (Snapdragon) por causa do driver Turnip.
- Pelo menos 6 GB de RAM e ~13 GB livres (jogo + sistema).
