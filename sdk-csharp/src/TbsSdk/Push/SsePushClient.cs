using System;
using System.Collections.Generic;
using System.IO;
using System.Text;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;
using TbsSdk.Configuration;
using TbsSdk.Core;

namespace TbsSdk.Push
{
    /// <summary>
    /// SSE 推送连接状态。
    /// </summary>
    public enum ConnectionStatus
    {
        /// <summary>空闲（未启动）。</summary>
        Idle,
        /// <summary>建连中。</summary>
        Connecting,
        /// <summary>已连接（hello 握手完成）。</summary>
        Connected,
        /// <summary>重连中（退避等待或换票建连）。</summary>
        Reconnecting,
        /// <summary>已关闭（主动关闭，不再重连）。</summary>
        Closed
    }

    /// <summary>
    /// hello 握手帧载荷。
    /// </summary>
    public sealed class HelloInfo
    {
        /// <summary>会话标识（后续上行帧均需携带）。</summary>
        public string SessionId { get; set; }

        /// <summary>协议版本（可空）。</summary>
        public int? Version { get; set; }

        /// <summary>服务端推荐心跳周期（毫秒，可空；空表示未下发，沿用本地 <c>Push.HeartbeatInterval</c>）。</summary>
        public long? HeartbeatIntervalMillis { get; set; }

        /// <summary>服务端最迟心跳期限（毫秒，可空；距上次心跳超过此值判定链路陈旧应主动重连）。</summary>
        public long? HeartbeatDeadlineMillis { get; set; }
    }

    /// <summary>
    /// SSE 推送连接管理器（对齐前端 push/sse-client.js 的完整协议流程）。
    /// <para>
    /// 协议层统一连接流程：认证签票据 → SSE 建连（ticket 作 query 参数，同时携带与 HTTP 同源的
    /// Authorization 令牌头）→ 收 hello 帧取 sessionId → 上行 SUBSCRIBE 订阅全部主题 →
    /// 周期 PING 保活。一次性 ticket 被服务端原子消费，故断线后必须换票重连，
    /// 退避策略为指数退避 + 随机抖动（1s 起，上限 30s）。
    /// </para>
    /// <para>主题与心跳/退避参数可通过 <see cref="TbsSdkOptions.Push"/> 覆盖；
    /// 提供 <see cref="SubscribeTopics"/>/<see cref="UnsubscribeTopics"/> 支持连接就绪后的动态增删主题。</para>
    /// </summary>
    public sealed class SsePushClient : IDisposable
    {
        private readonly TbsHttpClient _http;
        private readonly TbsSdkOptions _options;
        private readonly object _topicsSync = new object();
        private readonly List<string> _topics = new List<string>();
        private readonly Random _random = new Random();

        private string _token;
        private string _userId;
        private volatile string _sessionId;
        private volatile ConnectionStatus _status = ConnectionStatus.Idle;
        private volatile bool _manualClose;
        private int _reconnectAttempts;
        private CancellationTokenSource _lifetimeCts;
        private Task _connectLoop;
        private Timer _heartbeatTimer;

        /// <summary>连接代际：每次 Connect/Close 递增，用于作废旧循环的在途重建回调。</summary>
        private int _connectGeneration;

        /// <summary>服务端 hello/PONG 下发的推荐心跳周期（毫秒，0 表示未下发，沿用本地默认）。</summary>
        private long _recommendedHeartbeatMillis;

        /// <summary>服务端 hello/PONG 下发的最迟心跳期限（毫秒，0 表示未下发，不启用陈旧守卫）。</summary>
        private long _recommendedHeartbeatDeadlineMillis;

        /// <summary>最近一次收到服务端下行帧的时间戳（Unix 毫秒）；任意下行帧均为链路存活证据，用于陈旧判定。</summary>
        private long _lastDownlinkAt;

        /// <summary>心跳上行连续失败次数（收到任意下行帧或上行成功时清零）。</summary>
        private int _heartbeatFailures;

        /// <summary>服务端停机宽限期到期时刻（Unix 毫秒，0 表示未处于停机窗口）。</summary>
        private long _shutdownReconnectAt;

        /// <summary>本次建连尝试的取消源（心跳陈旧守卫据此打断阻塞的下行读以触发换票重连）。</summary>
        private volatile CancellationTokenSource _attemptCts;

        /// <summary>连接状态变更回调（对齐前端 onStatus）。</summary>
        public event Action<ConnectionStatus> StatusChanged;

        /// <summary>
        /// 收到 SIGNAL 信令或建连成功（hello 兜底）时触发（对齐前端 onSignal）。
        /// 信令本身无载荷，仅提示"该频道有新消息"，宿主应触发消息拉取。
        /// </summary>
        public event Action SignalReceived;

        /// <summary>hello 握手完成（携带 sessionId）。</summary>
        public event Action<HelloInfo> Hello;

        /// <summary>收到任意下行协议帧（signal/pong/data 等已按事件名归一化为帧结构）。</summary>
        public event Action<PushFrame> FrameReceived;

        /// <summary>连接异常（即将换票重连）。</summary>
        public event Action<Exception> ErrorOccurred;

        /// <summary>当前状态。</summary>
        public ConnectionStatus Status => _status;

        /// <summary>当前会话标识（握手完成后可用）。</summary>
        public string SessionId => _sessionId;

        /// <summary>当前订阅主题快照。</summary>
        public IReadOnlyList<string> Topics
        {
            get
            {
                lock (_topicsSync)
                {
                    return _topics.ToArray();
                }
            }
        }

        /// <summary>是否已主动关闭（关闭后不再重连）。</summary>
        public bool IsManuallyClosed => _manualClose;

        public SsePushClient(TbsHttpClient http, TbsSdkOptions options)
        {
            _http = http ?? throw new ArgumentNullException(nameof(http));
            _options = options ?? new TbsSdkOptions();
        }

        /// <summary>
        /// 配置连接参数（须在 <see cref="Connect"/> 前调用；重连后复用同一配置）。
        /// </summary>
        /// <param name="token">当前登录令牌。</param>
        /// <param name="userId">当前登录用户数字 id（缺省据此拼接 SIGNAL 频道 topicPrefix + userId）。</param>
        /// <param name="topics">订阅主题（缺省为 per-user 频道）。</param>
        public void Configure(string token, string userId = null, IEnumerable<string> topics = null)
        {
            if (string.IsNullOrEmpty(token))
            {
                throw new ArgumentException("登录令牌不能为空", nameof(token));
            }
            _token = token;
            _userId = userId;
            lock (_topicsSync)
            {
                _topics.Clear();
                _topics.AddRange(ResolveTopics(topics));
            }
        }

        /// <summary>
        /// 建立推送连接（幂等：同一代内连接循环正在运行则复用；显式重建时先取消旧循环再启动新循环）。
        /// </summary>
        public void Connect()
        {
            if (string.IsNullOrEmpty(_token))
            {
                throw new InvalidOperationException("必须先调用 Configure 提供登录令牌");
            }

            var generation = Interlocked.Increment(ref _connectGeneration);
            var existing = _connectLoop;
            if (existing != null && !existing.IsCompleted)
            {
                // 重登换票场景：旧循环仍在运行（退避等待或阻塞读中）。不能立即新建——
                // 两代循环会争用 _attemptCts/_heartbeatTimer，且旧循环 finally 会清掉新循环状态。
                // 先取消旧循环，待其彻底退出（含 finally）后再启动新循环。
                _manualClose = true;
                try
                {
                    _lifetimeCts?.Cancel();
                }
                catch (ObjectDisposedException)
                {
                    // 并发释放兜底
                }
                _ = existing.ContinueWith(
                    _ => StartConnectLoop(generation),
                    CancellationToken.None,
                    TaskContinuationOptions.ExecuteSynchronously,
                    TaskScheduler.Default);
                return;
            }

            StartConnectLoop(generation);
        }

        /// <summary>
        /// 启动一代新的连接循环：代际已被更新的重建请求/Close 作废时跳过。
        /// </summary>
        private void StartConnectLoop(int generation)
        {
            if (generation != Volatile.Read(ref _connectGeneration))
            {
                return;
            }
            var existing = _connectLoop;
            if (existing != null && !existing.IsCompleted)
            {
                return;
            }

            _manualClose = false;
            _reconnectAttempts = 0;
            var cts = new CancellationTokenSource();
            _lifetimeCts = cts;
            _connectLoop = Task.Run(() => ConnectLoopAsync(cts.Token));
        }

        /// <summary>
        /// 动态追加订阅主题：连接就绪时立即上行订阅帧；未就绪时仅登记，
        /// 待 hello 握手后随全量主题统一订阅。重复主题幂等忽略。
        /// </summary>
        public void SubscribeTopics(params string[] topics)
        {
            var resolved = ResolveTopics(topics);
            if (resolved.Count == 0)
            {
                return;
            }

            List<string> added;
            lock (_topicsSync)
            {
                added = new List<string>();
                foreach (var topic in resolved)
                {
                    if (!_topics.Contains(topic))
                    {
                        _topics.Add(topic);
                        added.Add(topic);
                    }
                }
            }

            if (_status == ConnectionStatus.Connected && !string.IsNullOrEmpty(_sessionId))
            {
                foreach (var topic in added)
                {
                    UploadFrame(new PushFrame
                    {
                        Version = _options.Push.ProtocolVersion,
                        Type = PushConstants.FrameTypeSubscribe,
                        Topic = topic
                    });
                }
            }
        }

        /// <summary>
        /// 动态移除订阅主题（连接就绪时同步上行退订帧）。
        /// </summary>
        public void UnsubscribeTopics(params string[] topics)
        {
            var resolved = ResolveTopics(topics);
            if (resolved.Count == 0)
            {
                return;
            }

            List<string> removed;
            lock (_topicsSync)
            {
                removed = resolved.FindAll(topic => _topics.Remove(topic));
            }

            if (_status == ConnectionStatus.Connected && !string.IsNullOrEmpty(_sessionId))
            {
                foreach (var topic in removed)
                {
                    UploadFrame(new PushFrame
                    {
                        Version = _options.Push.ProtocolVersion,
                        Type = PushConstants.FrameTypeUnsubscribe,
                        Topic = topic
                    });
                }
            }
        }

        /// <summary>
        /// 主动关闭连接（登出/程序退出调用），置位后不再重连。幂等。
        /// </summary>
        public void Close()
        {
            Interlocked.Increment(ref _connectGeneration);
            _manualClose = true;
            StopHeartbeat();
            _sessionId = null;
            _reconnectAttempts = 0;
            Interlocked.Exchange(ref _heartbeatFailures, 0);
            Interlocked.Exchange(ref _shutdownReconnectAt, 0);
            Interlocked.Exchange(ref _lastDownlinkAt, 0);

            var cts = _lifetimeCts;
            try
            {
                cts?.Cancel();
            }
            catch (ObjectDisposedException)
            {
                // 并发关闭时的兜底
            }

            SetStatus(ConnectionStatus.Closed);
        }

        /// <inheritdoc />
        public void Dispose()
        {
            Close();
        }

        // ---- 连接主循环 ----

        private async Task ConnectLoopAsync(CancellationToken cancellationToken)
        {
            while (!_manualClose && !cancellationToken.IsCancellationRequested)
            {
                CancellationTokenSource attemptCts = null;
                try
                {
                    // 每次建连一个独立取消源（链接到全局），供心跳陈旧守卫打断阻塞下行读而不动全局取消
                    attemptCts = CancellationTokenSource.CreateLinkedTokenSource(cancellationToken);
                    _attemptCts = attemptCts;
                    SetStatus(_reconnectAttempts > 0 ? ConnectionStatus.Reconnecting : ConnectionStatus.Connecting);

                    await OpenOnceAsync(attemptCts.Token).ConfigureAwait(false);
                    // OpenOnce 正常返回 = 服务端关闭了流，视为连接异常以触发换票重连
                    if (!_manualClose)
                    {
                        throw new TbsApiException("SSE 连接被服务端关闭");
                    }
                }
                catch (OperationCanceledException) when (cancellationToken.IsCancellationRequested || _manualClose)
                {
                    break;
                }
                catch (Exception ex)
                {
                    _options.Log(TbsSdkLogLevel.Warn, "[TbsSdk][push] SSE 连接异常，准备重连: " + ex.Message);
                    var errorHandler = ErrorOccurred;
                    if (errorHandler != null)
                    {
                        errorHandler(ex);
                    }
                }
                finally
                {
                    StopHeartbeat();
                    _attemptCts = null;
                    attemptCts?.Dispose();
                }

                if (_manualClose || cancellationToken.IsCancellationRequested)
                {
                    break;
                }

                // 指数退避 + 随机抖动（防惊群）；一次性 ticket 已消费，重连必须换票
                var delay = ComputeReconnectDelay();
                _reconnectAttempts++;
                SetStatus(ConnectionStatus.Reconnecting);
                _options.Log(TbsSdkLogLevel.Info,
                    "[TbsSdk][push] " + (int)delay.TotalMilliseconds + "ms 后第 " + _reconnectAttempts + " 次重连");

                try
                {
                    await Task.Delay(delay, cancellationToken).ConfigureAwait(false);
                }
                catch (OperationCanceledException)
                {
                    break;
                }
            }
        }

        /// <summary>
        /// 单次建连：签票据 → SSE 建连 → 逐行消费事件流直至流结束（响应与流资源在内部释放）。
        /// </summary>
        private async Task OpenOnceAsync(CancellationToken cancellationToken)
        {
            // 1. 认证签发一次性建连凭证（TTL 默认 60s）
            var authResult = await _http.PostAsync(PushConstants.AuthPath,
                new PushAuthForm { Token = _token, UserId = _userId },
                null, new TbsRequestOptions { ExplicitToken = _token }, cancellationToken).ConfigureAwait(false);

            if (_manualClose)
            {
                return;
            }

            var credential = authResult.GetData<PushCredential>();
            if (credential == null || string.IsNullOrEmpty(credential.Ticket))
            {
                throw new TbsApiException("推送认证未返回有效 ticket", result: authResult);
            }

            // 2. SSE 建连：票据作 query 参数（对齐前端），令牌走 Authorization 头（原生 HttpClient 无需 polyfill）
            var connectUrlQuery = new Dictionary<string, object>
            {
                ["push-ticket"] = credential.Ticket
            };
            var response = await _http.SendForStreamAsync(System.Net.Http.HttpMethod.Get,
                PushConstants.SseConnectPath, connectUrlQuery,
                new TbsRequestOptions { ExplicitToken = _token }, cancellationToken).ConfigureAwait(false);

            if (!response.IsSuccessStatusCode)
            {
                var status = (int)response.StatusCode;
                response.Dispose();
                throw new TbsApiException("SSE 建连失败: HTTP " + status, httpStatusCode: status);
            }

            // 3. 流式消费事件流。
            // netstandard2.0 的 ReadLineAsync/ReadAsStreamAsync 无 CancellationToken 重载，
            // 必须注册取消回调释放响应流，陈旧守卫/_lifetimeCts 才能打断阻塞中的下行读。
            using (response)
            using (var stream = await response.Content.ReadAsStreamAsync().ConfigureAwait(false))
            using (var reader = new StreamReader(stream, Encoding.UTF8))
            using (cancellationToken.Register(() => SafeDispose(response)))
            {
                var parser = new SseEventParser();
                while (true)
                {
                    var line = await reader.ReadLineAsync().ConfigureAwait(false);
                    if (line == null)
                    {
                        return; // 流结束（服务端关闭）
                    }
                    cancellationToken.ThrowIfCancellationRequested();

                    var sseEvent = parser.FeedLine(line);
                    if (sseEvent != null)
                    {
                        HandleEvent(sseEvent);
                        if (_manualClose)
                        {
                            return;
                        }
                    }
                }
            }
        }

        // ---- 事件处理 ----

        private void HandleEvent(SseEvent sseEvent)
        {
            // 任意下行帧都是链路存活的直接证据：刷新活性并清零上行心跳失败计数。
            // 上行 HTTP 偶发失败时只要下行仍可达，就不能判定会话已死而误关流。
            Interlocked.Exchange(ref _lastDownlinkAt, NowMs());
            Interlocked.Exchange(ref _heartbeatFailures, 0);

            switch (sseEvent.Event)
            {
                case PushConstants.EventHello:
                    HandleHello(sseEvent);
                    break;
                case PushConstants.EventSignal:
                    // 信令无载荷，仅提示频道有新消息，由宿主触发拉取
                    SignalReceived?.Invoke();
                    break;
                case PushConstants.EventPong:
                    // 服务端对 PING 的应答：采纳回带的推荐心跳值实现运行期自适应
                    var pongFrame = ParseFrame(sseEvent);
                    ApplyPongHeartbeatAdvice(pongFrame?.Payload);
                    FrameReceived?.Invoke(pongFrame);
                    break;
                case PushConstants.EventData:
                    FrameReceived?.Invoke(ParseFrame(sseEvent));
                    break;
                case PushConstants.EventError:
                    // 服务端错误帧：一次性 ticket 已消费，必须换票重连
                    throw new TbsApiException("收到 SSE error 帧: " + sseEvent.Data);
                default:
                    FrameReceived?.Invoke(ParseFrame(sseEvent));
                    break;
                case PushConstants.EventShutdown:
                    HandleShutdown(sseEvent);
                    break;
            }
        }

        private void HandleHello(SseEvent sseEvent)
        {
            var frame = ParseFrame(sseEvent);
            var hello = ParseHelloPayload(frame?.Payload);
            if (hello == null || string.IsNullOrEmpty(hello.SessionId))
            {
                _options.Log(TbsSdkLogLevel.Warn, "[TbsSdk][push] hello 帧解析失败，无法获取 sessionId");
                return;
            }

            _sessionId = hello.SessionId;
            Interlocked.Exchange(ref _recommendedHeartbeatMillis, hello.HeartbeatIntervalMillis ?? 0);
            Interlocked.Exchange(ref _recommendedHeartbeatDeadlineMillis, hello.HeartbeatDeadlineMillis ?? 0);
            Interlocked.Exchange(ref _lastDownlinkAt, NowMs());
            Interlocked.Exchange(ref _heartbeatFailures, 0);
            Interlocked.Exchange(ref _shutdownReconnectAt, 0);
            SubscribeAllRegistered();
            StartHeartbeat();
            _reconnectAttempts = 0;
            SetStatus(ConnectionStatus.Connected);

            var helloHandler = Hello;
            if (helloHandler != null)
            {
                helloHandler(hello);
            }

            // hello 握手成功后主动触发一次兜底拉取：补齐离线期间消息与丢失的信令
            SignalReceived?.Invoke();
        }

        /// <summary>
        /// 解析并校验 hello 帧 payload（JSON 字符串需二次解析），提取会话标识。
        /// 对齐前端 parseHelloPayload。
        /// </summary>
        public static HelloInfo ParseHelloPayload(string rawPayload)
        {
            if (string.IsNullOrEmpty(rawPayload))
            {
                return null;
            }

            try
            {
                using (var document = JsonDocument.Parse(rawPayload))
                {
                    var root = document.RootElement;
                    if (root.ValueKind != JsonValueKind.Object)
                    {
                        return null;
                    }

                    string sessionId = null;
                    if (root.TryGetProperty("sessionId", out var sessionElement) &&
                        sessionElement.ValueKind == JsonValueKind.String)
                    {
                        sessionId = sessionElement.GetString();
                    }
                    if (string.IsNullOrEmpty(sessionId))
                    {
                        return null;
                    }

                    int? version = null;
                    if (root.TryGetProperty("version", out var versionElement) &&
                        versionElement.ValueKind == JsonValueKind.Number &&
                        versionElement.TryGetInt32(out var versionValue))
                    {
                        version = versionValue;
                    }

                    long? heartbeatInterval = PositiveInt64(root, "heartbeatInterval");
                    long? heartbeatDeadline = PositiveInt64(root, "heartbeatDeadline");

                    return new HelloInfo
                    {
                        SessionId = sessionId,
                        Version = version,
                        HeartbeatIntervalMillis = heartbeatInterval,
                        HeartbeatDeadlineMillis = heartbeatDeadline
                    };
                }
            }
            catch (JsonException)
            {
                return null;
            }
        }

        /// <summary>
        /// 从 JSON 对象提取正数长整型毫秒值：缺失/非数字/非正数返回 null（视为服务端未下发）。
        /// </summary>
        private static long? PositiveInt64(JsonElement root, string name)
        {
            if (root.TryGetProperty(name, out var element) &&
                element.ValueKind == JsonValueKind.Number &&
                element.TryGetInt64(out var value) &&
                value > 0)
            {
                return value;
            }
            return null;
        }

        /// <summary>当前 Unix 毫秒时间戳。</summary>
        private static long NowMs()
        {
            return DateTimeOffset.Now.ToUnixTimeMilliseconds();
        }

        private static PushFrame ParseFrame(SseEvent sseEvent)
        {
            if (sseEvent == null || string.IsNullOrEmpty(sseEvent.Data))
            {
                return null;
            }
            try
            {
                return JsonSerializer.Deserialize<PushFrame>(sseEvent.Data, TbsSdkJson.DefaultOptions);
            }
            catch (JsonException)
            {
                return null;
            }
        }

        // ---- 主题与上行帧 ----

        private void SubscribeAllRegistered()
        {
            string[] topics;
            lock (_topicsSync)
            {
                topics = _topics.ToArray();
            }
            foreach (var topic in topics)
            {
                UploadFrame(new PushFrame
                {
                    Version = _options.Push.ProtocolVersion,
                    Type = PushConstants.FrameTypeSubscribe,
                    Topic = topic
                });
            }
        }

        /// <summary>
        /// 上行帧：失败仅告警不抛异常，返回值指示是否被服务端受理（供心跳失败计数判定）。
        /// </summary>
        private Task<bool> UploadFrameAsync(PushFrame frame)
        {
            var sessionId = _sessionId;
            if (string.IsNullOrEmpty(sessionId))
            {
                return Task.FromResult(false);
            }

            frame.Timestamp = DateTimeOffset.Now.ToUnixTimeMilliseconds();
            var type = frame.Type;
            var topic = frame.Topic;

            return Task.Run(async () =>
            {
                try
                {
                    await _http.PostAsync(PushConstants.SseUploadPath,
                        new PushUploadForm { SessionId = sessionId, Frame = frame },
                        null, new TbsRequestOptions { ExplicitToken = _token }).ConfigureAwait(false);
                    return true;
                }
                catch (Exception ex)
                {
                    _options.Log(TbsSdkLogLevel.Warn,
                        "[TbsSdk][push] 帧上行失败 type=" + type + " topic=" + topic + ": " + ex.Message);
                    return false;
                }
            });
        }

        /// <summary>上行帧 fire-and-forget（订阅/退订等无需感知结果）。</summary>
        private void UploadFrame(PushFrame frame)
        {
            _ = UploadFrameAsync(frame);
        }

        // ---- 心跳与重连 ----

        private void StartHeartbeat()
        {
            StopHeartbeat();
            var interval = ResolveHeartbeatInterval();
            if (interval <= TimeSpan.Zero)
            {
                return;
            }
            _heartbeatTimer = new Timer(OnHeartbeatTick, null, interval, interval);
        }

        /// <summary>
        /// 心跳周期：优先用服务端 hello/PONG 下发的推荐值，未下发时回退本地配置。
        /// </summary>
        private TimeSpan ResolveHeartbeatInterval()
        {
            var recommended = Interlocked.Read(ref _recommendedHeartbeatMillis);
            if (recommended > 0)
            {
                return TimeSpan.FromMilliseconds(recommended);
            }
            return _options.Push.HeartbeatInterval;
        }

        /// <summary>
        /// 采纳 PONG 回带的推荐心跳值：服务端在每次 PONG 应答中回带当前繁忙度推导的推荐值，
        /// 使长连接全生命周期可持续自适应周期（不仅限 hello）。仅在推荐周期实际变化时重建定时器
        ///（避免每个 PONG 重置导致节奏漂移）；老服务端 PONG 无载荷时不处理，保持现有节奏（向后兼容）。
        /// </summary>
        /// <param name="rawPayload">PONG 帧 payload（可含 heartbeatInterval/heartbeatDeadline）。</param>
        private void ApplyPongHeartbeatAdvice(string rawPayload)
        {
            if (string.IsNullOrEmpty(rawPayload))
            {
                return;
            }
            long? interval;
            long? deadline;
            try
            {
                using (var document = JsonDocument.Parse(rawPayload))
                {
                    var root = document.RootElement;
                    if (root.ValueKind != JsonValueKind.Object)
                    {
                        return;
                    }
                    interval = PositiveInt64(root, "heartbeatInterval");
                    deadline = PositiveInt64(root, "heartbeatDeadline");
                }
            }
            catch (JsonException)
            {
                return;
            }
            if (interval == null && deadline == null)
            {
                return;
            }
            var previous = Interlocked.Read(ref _recommendedHeartbeatMillis);
            if (interval.HasValue)
            {
                Interlocked.Exchange(ref _recommendedHeartbeatMillis, interval.Value);
            }
            if (deadline.HasValue)
            {
                Interlocked.Exchange(ref _recommendedHeartbeatDeadlineMillis, deadline.Value);
            }
            if (interval.HasValue && interval.Value != previous)
            {
                _options.Log(TbsSdkLogLevel.Info,
                    "[TbsSdk][push] 服务端 PONG 下发新心跳周期 " + interval.Value + "ms，重建心跳定时器");
                StartHeartbeat();
            }
        }

        private void OnHeartbeatTick(object state)
        {
            try
            {
                // 会话不存在（尚未握手/已重连中）或处于服务端停机宽限期时跳过本轮心跳
                if (string.IsNullOrEmpty(_sessionId) || Interlocked.Read(ref _shutdownReconnectAt) > 0)
                {
                    return;
                }

                // 链路陈旧守卫：下行静默时长超过服务端 deadline（未下发时用本地看门狗兜底）即打断本次连接。
                // 任意下行帧都会刷新活性，故下行流半开而阻塞读未报错的场景也能被识别。
                var deadline = Interlocked.Read(ref _recommendedHeartbeatDeadlineMillis);
                if (deadline <= 0)
                {
                    deadline = (long)_options.Push.DownlinkIdleTimeout.TotalMilliseconds;
                }
                var last = Interlocked.Read(ref _lastDownlinkAt);
                if (deadline > 0 && last > 0 && NowMs() - last > deadline)
                {
                    _options.Log(TbsSdkLogLevel.Warn, "[TbsSdk][push] 下行长时间无帧，判定链路陈旧，换票重连");
                    InvalidateAttempt();
                    return;
                }

                var pingStartedAt = NowMs();
                _ = UploadFrameAsync(new PushFrame
                {
                    Version = _options.Push.ProtocolVersion,
                    Type = PushConstants.FrameTypePing
                }).ContinueWith(task =>
                {
                    if (task.Status == TaskStatus.RanToCompletion && task.Result)
                    {
                        Interlocked.Exchange(ref _heartbeatFailures, 0);
                        return;
                    }
                    // 上行失败但期间收到过下行帧：会话仍活，仅上行链路问题，不判定会话已死
                    if (Interlocked.Read(ref _lastDownlinkAt) >= pingStartedAt)
                    {
                        return;
                    }
                    var failures = Interlocked.Increment(ref _heartbeatFailures);
                    var max = _options.Push.HeartbeatMaxFailures;
                    if (max > 0 && failures >= max)
                    {
                        _options.Log(TbsSdkLogLevel.Warn,
                            "[TbsSdk][push] 心跳连续失败且下行静默，判定会话已死，换票重连");
                        InvalidateAttempt();
                    }
                });
            }
            catch (Exception ex)
            {
                _options.Log(TbsSdkLogLevel.Warn, "[TbsSdk][push] 心跳处理异常: " + ex.Message);
            }
        }

        private void StopHeartbeat()
        {
            var timer = Interlocked.Exchange(ref _heartbeatTimer, null);
            timer?.Dispose();
        }

        /// <summary>
        /// 处理服务端优雅停机通知：停心跳，并按载荷宽限期延迟换票重连，避免与停机窗口重叠。
        /// </summary>
        private void HandleShutdown(SseEvent sseEvent)
        {
            StopHeartbeat();
            long graceMillis = 0;
            var frame = ParseFrame(sseEvent);
            var payload = frame?.Payload;
            if (!string.IsNullOrEmpty(payload))
            {
                try
                {
                    using (var document = JsonDocument.Parse(payload))
                    {
                        var root = document.RootElement;
                        if (root.ValueKind == JsonValueKind.Object &&
                            root.TryGetProperty("graceMillis", out var graceElement) &&
                            graceElement.ValueKind == JsonValueKind.Number &&
                            graceElement.TryGetInt64(out var graceValue) && graceValue > 0)
                        {
                            graceMillis = graceValue;
                        }
                    }
                }
                catch (JsonException)
                {
                    // 载荷非法时按无宽限期处理
                }
            }
            var jitter = (long)_options.Push.ReconnectJitter.TotalMilliseconds;
            var delay = graceMillis + (jitter > 0 ? (long)(_random.NextDouble() * jitter) : 0);
            Interlocked.Exchange(ref _shutdownReconnectAt, NowMs() + delay);
            _options.Log(TbsSdkLogLevel.Info,
                "[TbsSdk][push] 收到服务端停机通知，宽限期 " + graceMillis + "ms，窗口内不重连");
            FrameReceived?.Invoke(frame);
        }

        /// <summary>
        /// 打断本次建连尝试的下行阻塞读以触发换票重连（不影响全局生命周期令牌）。
        /// </summary>
        private void InvalidateAttempt()
        {
            try
            {
                _attemptCts?.Cancel();
            }
            catch (ObjectDisposedException)
            {
                // 尝试已结束，忽略并发释放
            }
        }

        /// <summary>
        /// 取消回调中安全释放响应流：netstandard2.0 的 ReadLineAsync 无令牌重载，
        /// 只能靠释放流让阻塞读抛异常退出。
        /// </summary>
        private static void SafeDispose(System.Net.Http.HttpResponseMessage response)
        {
            try
            {
                response?.Dispose();
            }
            catch (Exception)
            {
                // 释放失败不影响重连流程
            }
        }

        private TimeSpan ComputeReconnectDelay()
        {
            var shutdownAt = Interlocked.Exchange(ref _shutdownReconnectAt, 0);
            if (shutdownAt > 0)
            {
                return TimeSpan.FromMilliseconds(Math.Max(0, shutdownAt - NowMs()));
            }
            var push = _options.Push;
            var delay = Math.Min(
                push.ReconnectMaxDelay.TotalMilliseconds,
                push.ReconnectBaseDelay.TotalMilliseconds * Math.Pow(2, _reconnectAttempts));
            var jitter = push.ReconnectJitter.TotalMilliseconds;
            if (jitter > 0)
            {
                delay += _random.NextDouble() * jitter;
            }
            return TimeSpan.FromMilliseconds(Math.Max(0, delay));
        }

        // ---- 状态与工具 ----

        private void SetStatus(ConnectionStatus status)
        {
            if (_status == status)
            {
                return;
            }
            _status = status;
            var handler = StatusChanged;
            if (handler != null)
            {
                handler(status);
            }
        }

        /// <summary>
        /// 归一化主题入参：过滤非法项；入参为空时回退为 per-user 缺省 SIGNAL 频道（topicPrefix + userId）。
        /// 对齐前端 _resolveTopics。
        /// </summary>
        private List<string> ResolveTopics(IEnumerable<string> topics)
        {
            var valid = new List<string>();
            if (topics != null)
            {
                foreach (var topic in topics)
                {
                    if (!string.IsNullOrWhiteSpace(topic))
                    {
                        valid.Add(topic.Trim());
                    }
                }
            }
            if (valid.Count > 0)
            {
                return valid;
            }
            return _userId != null
                ? new List<string> { _options.Push.TopicPrefix + _userId }
                : new List<string>();
        }
    }
}
