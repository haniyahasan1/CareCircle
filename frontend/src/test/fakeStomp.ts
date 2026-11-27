import type { IMessage } from '@stomp/stompjs'

type Config = {
  brokerURL?: string
  beforeConnect?: (client: FakeStompClient) => void | Promise<void>
  onConnect?: () => void
  onWebSocketClose?: () => void
}

/**
 * Stands in for @stomp/stompjs's Client in component tests (see setup.ts): no network,
 * "connects" immediately, and lets a test push messages with emit().
 */
export class FakeStompClient {
  static instances: FakeStompClient[] = []

  connectHeaders: Record<string, string> = {}
  subscriptions = new Map<string, (message: IMessage) => void>()
  active = false
  private readonly config: Config

  constructor(config: Config) {
    this.config = config
    FakeStompClient.instances.push(this)
  }

  activate() {
    this.active = true
    void (async () => {
      await this.config.beforeConnect?.(this)
      if (this.active) this.config.onConnect?.()
    })()
  }

  async deactivate() {
    this.active = false
  }

  subscribe(destination: string, callback: (message: IMessage) => void) {
    this.subscriptions.set(destination, callback)
    return { unsubscribe: () => this.subscriptions.delete(destination) }
  }

  /** Delivers a message as if the server had broadcast it. */
  emit(destination: string, body: unknown) {
    this.subscriptions.get(destination)?.({ body: JSON.stringify(body) } as IMessage)
  }

  static latest(): FakeStompClient {
    return FakeStompClient.instances[FakeStompClient.instances.length - 1]
  }
}
