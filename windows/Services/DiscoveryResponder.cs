using System.Net;
using System.Net.Sockets;
using System.Text;

namespace AudioHub.Services;

/// <summary>
/// Lets phones on the same network find this PC automatically.
/// A phone broadcasts "BAH-DISCOVER1" to UDP port 5531; we answer the sender directly with
/// "BAH-HERE1|&lt;pc name&gt;|&lt;audio port&gt;". The phone takes our address from the reply packet itself.
/// </summary>
public sealed class DiscoveryResponder : IDisposable
{
    public const int Port = 5531;
    private const string Request = "BAH-DISCOVER1";

    private readonly UdpClient _udp;
    private readonly CancellationTokenSource _cts = new();
    private readonly byte[] _reply;

    public DiscoveryResponder(int audioPort)
    {
        _reply = Encoding.UTF8.GetBytes($"BAH-HERE1|{Environment.MachineName}|{audioPort}");

        _udp = new UdpClient(AddressFamily.InterNetwork);
        _udp.Client.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.ReuseAddress, true);
        _udp.Client.Bind(new IPEndPoint(IPAddress.Any, Port));

        _ = Task.Run(LoopAsync);
    }

    private async Task LoopAsync()
    {
        var ct = _cts.Token;
        while (!ct.IsCancellationRequested)
        {
            try
            {
                var result = await _udp.ReceiveAsync(ct);
                if (Encoding.UTF8.GetString(result.Buffer) == Request)
                {
                    await _udp.SendAsync(_reply, _reply.Length, result.RemoteEndPoint);
                }
            }
            catch (OperationCanceledException) { break; }
            catch (ObjectDisposedException) { break; }
            catch (SocketException)
            {
                // For example a phone that disappeared between request and reply. Keep listening.
            }
        }
    }

    public void Dispose()
    {
        _cts.Cancel();
        _udp.Dispose();
    }
}
