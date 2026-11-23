using System.Buffers.Binary;
using System.IO;
using System.Net.Sockets;
using System.Security.Cryptography;

namespace AudioHub.Services;

/// <summary>
/// Authenticated AES-256-GCM framing for Audio Hub Wi-Fi streams (BAE1, BAM2, BAP2).
/// Wire format per frame:
///   [uint32_LE ciphertextLen] [ciphertext (plaintextLen bytes)] [tag (16 bytes)]
/// Nonce (12 bytes): [direction (1=phone->pc, 2=pc->phone), 0, 0, 0, uint64_LE counter].
/// Associated data (AAD): the 12-byte stream header.
/// </summary>
public sealed class StreamCrypto : IDisposable
{
    public const int TagSize = 16;
    public const int MaxFrameBytes = 256 * 1024;

    private readonly AesGcm _aes;
    private readonly byte _direction;
    private readonly byte[] _aad;
    private readonly byte[] _nonce = new byte[12];
    private ulong _counter;

    public StreamCrypto(byte[] sessionKey, byte direction, byte[] headerAad)
    {
        _aes = new AesGcm(sessionKey, TagSize);
        _direction = direction;
        _aad = headerAad.ToArray();
    }

    private void FillNonce()
    {
        _nonce[0] = _direction;
        _nonce[1] = 0;
        _nonce[2] = 0;
        _nonce[3] = 0;
        BinaryPrimitives.WriteUInt64LittleEndian(_nonce.AsSpan(4, 8), _counter++);
    }

    /// <summary>Encrypts [plaintext] into [outPacket] = [4-byte len][ciphertext][16-byte tag] and returns total bytes.</summary>
    public int EncryptFrame(ReadOnlySpan<byte> plaintext, Span<byte> outPacket)
    {
        int len = plaintext.Length;
        BinaryPrimitives.WriteUInt32LittleEndian(outPacket[..4], (uint)len);
        FillNonce();
        _aes.Encrypt(_nonce, plaintext, outPacket.Slice(4, len), outPacket.Slice(4 + len, TagSize), _aad);
        return 4 + len + TagSize;
    }

    /// <summary>Reads and decrypts one frame from [stream]. Returns 0 on clean EOF, or plaintext byte count.</summary>
    public async Task<int> ReadDecryptedFrameAsync(NetworkStream stream, byte[] lenBuf, byte[] cipherBuf, byte[] plainBuf, CancellationToken ct)
    {
        if (!await ReadExactAsync(stream, lenBuf, 4, ct)) return 0;
        int len = BinaryPrimitives.ReadInt32LittleEndian(lenBuf);
        if (len <= 0 || len > MaxFrameBytes || len > plainBuf.Length || len + TagSize > cipherBuf.Length)
            throw new InvalidDataException($"Invalid encrypted frame length ({len}).");

        if (!await ReadExactAsync(stream, cipherBuf, len + TagSize, ct)) return 0;

        FillNonce();
        _aes.Decrypt(
            _nonce,
            cipherBuf.AsSpan(0, len),
            cipherBuf.AsSpan(len, TagSize),
            plainBuf.AsSpan(0, len),
            _aad);
        return len;
    }

    private static async Task<bool> ReadExactAsync(NetworkStream stream, byte[] buffer, int count, CancellationToken ct)
    {
        int offset = 0;
        while (offset < count)
        {
            int n = await stream.ReadAsync(buffer.AsMemory(offset, count - offset), ct);
            if (n == 0) return false;
            offset += n;
        }
        return true;
    }

    public void Dispose() => _aes.Dispose();
}
