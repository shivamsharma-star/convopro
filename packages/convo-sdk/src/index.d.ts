export interface ConvoClientOptions {
  /** Your Convo API key (e.g. "ck_live_..."). Required for messaging, calling & usage endpoints. */
  apiKey?: string;
  /** Override base URL (defaults to "https://convopro.softmax.in"). */
  baseUrl?: string;
  /** Request timeout in milliseconds (defaults to 15000). */
  timeoutMs?: number;
}

export interface SendMessageParams {
  fromConvoId?: string;
  fromUserId?: number;
  toConvoId?: string;
  toUserId?: number;
  text: string;
  metadata?: Record<string, unknown>;
}

export interface SendMessageResponse {
  ok: boolean;
  messageId: string;
  from: string;
  to: string;
  tokensCharged: number;
  tokenBalance: number;
}

export interface WorkspaceMessageParams {
  workspaceId?: number;
  workspaceCode?: string;
  customerConvoId?: string;
  customerId?: number;
  /** Guest visitor display name when visitor has NO Convo account. */
  guestName?: string;
  guestSessionId?: string;
  visitorName?: string;
  text: string;
}

export interface WsTicketParams {
  workspaceId?: number;
  workspaceCode?: string;
  customerConvoId?: string;
  customerId?: number;
  guestName?: string;
  guestSessionId?: string;
}

export interface WsTicketResponse {
  ok: boolean;
  wsTicket: string;
  wsUrl: string;
  sessionUserId: number;
  isGuest: boolean;
  displayName: string;
  workspaceId?: number;
  guestSessionId?: string;
  expiresAt: string;
}

export interface WorkspaceMessageResponse {
  ok: boolean;
  messageId: string;
  workspaceId: number;
  direction: "to_workspace" | "from_workspace";
  customerConvoId: string;
  tokensCharged: number;
  tokenBalance: number;
}

export interface WorkspaceSearchParams {
  keyword?: string;
  lat?: number;
  lng?: number;
  maxKm?: number;
}

export interface WorkspaceInfo {
  id: number;
  workspaceCode: string;
  name: string;
  category: string;
  location: string;
  latitude?: number;
  longitude?: number;
  distanceKm?: number;
  about: string;
  extraInfo: string;
  avatarUrl: string;
}

export interface InitiateCallParams {
  fromConvoId?: string;
  fromUserId?: number;
  toConvoId?: string;
  toUserId?: number;
  workspaceId?: number;
  callType?: "audio" | "video";
}

export interface InitiateCallResponse {
  ok: boolean;
  callId: string;
  callType: "audio" | "video";
  targetConvoId: string;
  signalingWs: string;
  tokensCharged: number;
  tokenBalance: number;
}

export interface UsageResponse {
  id: number;
  keyPrefix: string;
  label: string;
  tokenBalance: number;
  totalUsedTokens: number;
  active: boolean;
  costs: {
    messageSend: number;
    workspaceMessage: number;
    callInitiate: number;
    workspaceSearch: number;
  };
  recentTransactions: Array<{
    id: number;
    packName: string | null;
    tokensDelta: number;
    balanceAfter: number;
    reason: string;
    referenceId: string;
    createdAt: string;
  }>;
}

export declare class ConvoApiError extends Error {
  statusCode: number;
  details?: unknown;
  constructor(message: string, statusCode: number, details?: unknown);
}

export declare class ConvoClient {
  constructor(options?: ConvoClientOptions);
  messages: {
    send(params: SendMessageParams): Promise<SendMessageResponse>;
  };
  workspaces: {
    sendMessage(params: WorkspaceMessageParams): Promise<WorkspaceMessageResponse>;
    replyAsWorkspace(params: WorkspaceMessageParams): Promise<WorkspaceMessageResponse>;
    search(params?: WorkspaceSearchParams): Promise<WorkspaceInfo[]>;
  };
  calls: {
    initiate(params: InitiateCallParams): Promise<InitiateCallResponse>;
    signal(
      action: "CALL_OFFER" | "CALL_ANSWER" | "ICE_CANDIDATE" | "CALL_END" | "CALL_REJECTED",
      payload: Record<string, unknown>
    ): Promise<{ ok: boolean }>;
  };
  realtime: {
    createWsTicket(params?: WsTicketParams): Promise<WsTicketResponse>;
  };
  usage: {
    getBalance(): Promise<UsageResponse>;
  };
}

export default ConvoClient;
