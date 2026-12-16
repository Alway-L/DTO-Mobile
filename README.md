<p align="center"><img src="docs/dto-mobile-icon.png" width="160" alt="Ícone do DTO Mobile"></p>

<h1 align="center">DTO Mobile</h1>

<p align="center"><b>Projeto de fã, não oficial.</b> Não é feito nem mantido pela equipe do Digital Tales Origin.</p>

## O que é

Um app Android que roda o cliente de PC do Digital Tales Origin no celular, usando **Wine + Box64 + DXVK + Turnip**, no mesmo estilo do Winlator.

- **O app não contém o jogo.** Cada pessoa instala o Digital Tales Origin pelo instalador oficial e escolhe a pasta no app.
- **Nada de burlar proteção.** O app abre o jogo pelo launcher oficial e não mexe no EasyAntiCheat. Se o anti-cheat não aceitar o Wine, o jogo não abre; isso só a equipe do jogo pode liberar.
- Celulares com **Snapdragon (GPU Adreno)** são os mais indicados.

## Status

Em fase de testes. As versões de teste ficam em **[Releases](../../releases)**.

## Recursos

- Escolha da pasta do jogo, sem copiar arquivos para dentro do app
- DirectX 9/10/11 via DXVK, VC++ e componentes do Windows já instalados
- Controles na tela editáveis e suporte a controle Bluetooth/USB com mapeamento
- Modo Recomendado (o app escolhe driver, resolução e FPS pelo celular) e modo Manual
- Download e troca de drivers de GPU, logs de diagnóstico

## Como compilar

Cada envio para a branch `main` gera o APK sozinho pelo GitHub Actions (aba **Actions** e página **Releases**).
Para compilar no PC: abra a pasta no Android Studio e use **Build → Build APK(s)**.

## Créditos

- [Winlator](https://github.com/brunodev85/winlator), de brunodev85 — base deste projeto
- [Wine](https://www.winehq.org), [Box64](https://github.com/ptitSeb/box64), [DXVK](https://github.com/doitsujin/dxvk), [Mesa Turnip](https://docs.mesa3d.org)
- Desenvolvimento: **Dev Alway-L**

As licenças dos projetos acima continuam valendo para as partes deles. Veja o arquivo `LICENSE` de cada um.

Digital Tales Origin e todos os nomes relacionados pertencem aos seus donos. Este projeto não tem vínculo com eles.
