# Reprodutor Livre

Reprodutor de música para Android, de código aberto, criado do zero.

## Recursos
- Biblioteca por músicas, álbuns, artistas, gêneros e pastas
- Playlists, fila de reprodução, tocar a seguir, aleatório e repetir
- Reprodução sem intervalos (gapless), notificação e controles na tela de bloqueio
- Equalizador com presets, graves, virtualizador e ganho de volume
- Velocidade de reprodução e timer para dormir
- Abre músicas diretamente pelo gerenciador de arquivos / downloads
- **Letra:** botão "Buscar letra na internet" na tela da música (fonte: LRCLIB, gratuito). A letra fica salva no aparelho.
- **Pesquisa por letra:** na aba Pesquisar, digite um trecho da letra e a música aparece.
  Só funciona para músicas que já têm letra salva; use "Baixar letras de toda a biblioteca" para preencher tudo.

## Como gerar o APK (sem instalar nada)
1. Crie uma conta gratuita em https://github.com
2. Clique em **New repository**, dê um nome (ex.: reprodutor-livre) e crie.
3. Clique em **uploading an existing file** e arraste TODO o conteúdo desta pasta
   (inclusive a pasta oculta `.github`). Clique em **Commit changes**.
4. Abra a aba **Actions**. O trabalho "Gerar APK" roda sozinho (leva ~5-10 min).
   Se não iniciar, clique em "Gerar APK" > **Run workflow**.
5. Quando ficar verde, abra a execução e baixe **ReprodutorLivre-APK** em *Artifacts*.
   Descompacte o zip e instale o `app-debug.apk` no celular (permita "fontes desconhecidas").

## Alternativa: Android Studio
Abra esta pasta no Android Studio e use *Build > Build APK(s)*.

## Ajustes (aba "Ajustes")
- **Biblioteca:** ler todo o aparelho ou só pastas escolhidas, pastas ignoradas, duração mínima, ordenação e atualizar.
  Ao escolher uma pasta, o app lê os arquivos direto dela, mesmo os que o Android ainda não indexou
  (a primeira leitura de pastas grandes pode demorar).
- **Reprodução:** pausar ao desconectar o fone, foco de áudio, pular silêncio.
- **Aparência:** tema claro/escuro/sistema e cores do sistema.
- **Letras:** busca automática, tela ligada na letra e apagar letras salvas.

## Capas
- **Editar capa:** menu ⋮ de qualquer música ou botão "Editar capa" na tela Tocando agora. Escolha uma imagem da galeria
  ou busque na internet, e aplique só à música ou ao álbum inteiro. Os arquivos de música não são alterados.
- **Busca automática:** procura sozinha as capas que faltam (MusicBrainz / Cover Art Archive), por padrão somente no Wi-Fi.
  Pode ser desligada em Ajustes > Capas dos álbuns.

## Ícone e créditos
- **Ícone do aplicativo:** Ajustes > Aparência. Oficial (azul), Preto ou Branco.
- **Créditos:** Ajustes > Sobre > Créditos.
