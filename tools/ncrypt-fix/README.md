# ncrypt.dll corrigida (Wine)

O launcher do Digital Tales Origin lê uma chave ECC no formato "genérico"
(`BCRYPT_ECDSA_PUBLIC_GENERIC_MAGIC`). O `NCryptImportKey` do Wine ainda não
aceita esse formato e o launcher mostra "trust-invalido: spki ilegível (0x80090029)".

Esta pasta tem o `dlls/ncrypt/main.c` do Wine (master) com uma pequena correção
(`ncrypt-ecc-generic.patch`) que converte a chave genérica para P-256/P-384/P-521
antes de passar para o `bcrypt`. Nada do jogo é modificado.

O app copia a DLL para `C:\windows\system32` do Wine e usa `WINEDLLOVERRIDES=ncrypt=n,b`.

Licença: LGPL 2.1 ou posterior (igual ao Wine). Código original: https://gitlab.winehq.org/wine/wine

## Compilar

```
pip install ziglang
python3 -m ziglang cc -target x86_64-windows-gnu -O2 -shared -DBCRYPT_ECDSA_ALGORITHM='L"ECDSA"' -I. main.c ncrypt.def -lbcrypt -o ncrypt.dll
```
