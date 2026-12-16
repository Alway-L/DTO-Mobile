package com.winlator;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * "Memória estendida (4 GB)": liga o bit Large Address Aware no cabecalho do executavel.
 *
 * O Mercenaries2.exe e um programa de 32 bits sem esse bit, entao so enxerga 2 GB de memoria.
 * Logo ao abrir ele reserva um bloco unico de ~610 MB; com o Wine + DXVK ocupando parte desses
 * 2 GB, as vezes nao sobra um pedaco continuo desse tamanho e o jogo fecha com
 * "insufficient RAM (610 MB Required)" (visto no log: allocate_virtual_memory out of memory, size 26226000).
 * Com o bit ligado ele passa a enxergar 4 GB. E a mesma correcao do conhecido "4GB Patch":
 * muda so 1 bit do cabecalho, nada do codigo do jogo, e pode ser desfeita desligando a opcao.
 */
public final class M2Exe {
    private static final int IMAGE_FILE_LARGE_ADDRESS_AWARE = 0x0020;

    private M2Exe() {}

    /** Resultado: null = ok/nada a fazer, ou mensagem de erro para o log. */
    public static String setLargeAddressAware(File exe, boolean enable) {
        if (exe == null || !exe.isFile()) return "executável não encontrado";
        try (RandomAccessFile f = new RandomAccessFile(exe, exe.canWrite() ? "rw" : "r")) {
            if (f.length() < 0x200) return "arquivo pequeno demais";
            if (f.readUnsignedByte() != 'M' || f.readUnsignedByte() != 'Z') return "não é um executável do Windows";
            f.seek(0x3c);
            long pe = Integer.reverseBytes(f.readInt()) & 0xffffffffL;
            if (pe <= 0 || pe > f.length() - 24) return "cabeçalho PE inválido";
            f.seek(pe);
            if (Integer.reverseBytes(f.readInt()) != 0x00004550) return "assinatura PE inválida";
            long charPos = pe + 4 + 18; // IMAGE_FILE_HEADER.Characteristics
            f.seek(charPos);
            int ch = Short.reverseBytes(f.readShort()) & 0xffff;
            boolean has = (ch & IMAGE_FILE_LARGE_ADDRESS_AWARE) != 0;
            if (has == enable) return null;
            if (!exe.canWrite()) return "a pasta do jogo não permite gravação";
            int newCh = enable ? (ch | IMAGE_FILE_LARGE_ADDRESS_AWARE) : (ch & ~IMAGE_FILE_LARGE_ADDRESS_AWARE);
            f.seek(charPos);
            f.writeShort(Short.reverseBytes((short)newCh));
            return null;
        }
        catch (IOException e) {
            return "erro ao ler o executável: " + e.getMessage();
        }
    }
}
