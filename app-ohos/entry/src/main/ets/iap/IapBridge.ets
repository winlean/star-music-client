import { common } from '@kit.AbilityKit';
import { BusinessError } from '@kit.BasicServicesKit';
import { iap } from '@kit.IAPKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { StarIapResult } from 'libentry.so';

const DOMAIN: number = 0x0001;
const TAG: string = 'StarMusicIAP';

interface QueryItem {
  productId: string;
  productType: string;
}

interface IapRequest {
  op: string;
  queries?: QueryItem[];
  productId?: string;
  productType?: string;
  developerPayload?: string;
  purchaseToken?: string;
  purchaseOrderId?: string;
  productTypes?: string[];
  includeEntitlements?: boolean;
}

interface ProductReply {
  productId: string;
  name: string;
  description: string;
  localPrice: string;
  microPrice: number;
  currency: string;
}

interface IapReply {
  status: string;
  code?: number;
  message?: string;
  products?: ProductReply[];
  purchaseData?: string;
  purchaseDataList?: string[];
}

/**
 * 鸿蒙应用内支付桥接：封装 @kit.IAPKit 的环境检查、商品查询、下单支付、确认发货与补单查询。
 */
export class IapBridge {
  private readonly context: common.UIAbilityContext;
  private disposed: boolean = false;

  constructor(context: common.UIAbilityContext) {
    this.context = context;
  }

  dispose(): void {
    this.disposed = true;
  }

  handle(requestId: number, requestJson: string): void {
    let request: IapRequest;
    try {
      request = JSON.parse(requestJson) as IapRequest;
    } catch (error) {
      this.reply(requestId, { status: 'failed', message: `Invalid IAP request JSON: ${JSON.stringify(error)}` });
      return;
    }
    this.dispatch(requestId, request).catch((error: object) => {
      const err = error as BusinessError;
      hilog.error(DOMAIN, TAG, 'IAP op %{public}s failed: code=%{public}s msg=%{public}s',
        request.op, String(err?.code ?? ''), String(err?.message ?? JSON.stringify(error)));
      this.reply(requestId, this.mapError(err));
    });
  }

  private async dispatch(requestId: number, request: IapRequest): Promise<void> {
    switch (request.op) {
      case 'checkEnvironment': {
        await iap.queryEnvironmentStatus(this.context);
        this.reply(requestId, { status: 'ok' });
        break;
      }
      case 'queryProducts': {
        const grouped = new Map<number, string[]>();
        for (const item of request.queries ?? []) {
          const type = this.toProductType(item.productType);
          const list = grouped.get(type) ?? [];
          if (!list.includes(item.productId)) {
            list.push(item.productId);
          }
          grouped.set(type, list);
        }
        const results: ProductReply[] = [];
        for (const entry of grouped.entries()) {
          const productType = entry[0];
          const productIds = entry[1];
          if (productIds.length === 0) {
            continue;
          }
          const products = await iap.queryProducts(this.context, {
            productType: productType,
            productIds: productIds,
          });
          for (const p of products) {
            results.push({
              productId: p.id,
              name: p.name,
              description: p.description,
              localPrice: p.localPrice ?? p.price,
              microPrice: p.microPrice,
              currency: p.currency,
            });
          }
        }
        this.reply(requestId, { status: 'ok', products: results });
        break;
      }
      case 'createPurchase': {
        const productId = request.productId ?? '';
        const productType = this.toProductType(request.productType);
        const param: iap.PurchaseParameter = {
          productId: productId,
          productType: productType,
          developerPayload: (request.developerPayload ?? '').slice(0, 256),
        };
        const result = await iap.createPurchase(this.context, param);
        this.reply(requestId, { status: 'ok', purchaseData: result.purchaseData });
        break;
      }
      case 'finishPurchase': {
        const productType = this.toProductType(request.productType);
        const token = request.purchaseToken ?? '';
        const orderId = request.purchaseOrderId ?? '';
        try {
          await iap.finishPurchase(this.context, {
            productType: productType,
            purchaseToken: token,
            purchaseOrderId: orderId,
          });
          this.reply(requestId, { status: 'ok' });
        } catch (error) {
          const err = error as BusinessError;
          if (err?.code === iap.IAPErrorCode.PURCHASE_FINISHED) {
            this.reply(requestId, { status: 'ok' });
          } else {
            throw error as Error;
          }
        }
        break;
      }
      case 'queryPurchases': {
        const types = (request.productTypes && request.productTypes.length > 0)
          ? request.productTypes
          : ['non_renewable', 'consumable', 'auto_renewable'];
        const seenTypes = new Set<number>();
        const collected: string[] = [];
        for (const rawType of types) {
          const pt = this.toProductType(rawType);
          if (seenTypes.has(pt)) {
            continue;
          }
          seenTypes.add(pt);
          await this.collectPurchases(pt, iap.PurchaseQueryType.UNFINISHED, collected);
          if (request.includeEntitlements !== false &&
            (pt === iap.ProductType.AUTORENEWABLE || pt === iap.ProductType.NONRENEWABLE)) {
            await this.collectPurchases(pt, iap.PurchaseQueryType.CURRENT_ENTITLEMENT, collected);
          }
        }
        this.reply(requestId, { status: 'ok', purchaseDataList: collected });
        break;
      }
      default:
        this.reply(requestId, { status: 'failed', message: `Unsupported IAP op: ${request.op}` });
        break;
    }
  }

  private async collectPurchases(
    productType: iap.ProductType,
    queryType: iap.PurchaseQueryType,
    out: string[],
  ): Promise<void> {
    let token: string | undefined = undefined;
    do {
      const res: iap.QueryPurchaseResult = await iap.queryPurchases(this.context, {
        productType: productType,
        queryType: queryType,
        continuationToken: token,
      });
      for (const item of res.purchaseDataList) {
        if (!out.includes(item)) {
          out.push(item);
        }
      }
      token = res.continuationToken;
    } while (token && token.length > 0);
  }

  private toProductType(raw?: string): iap.ProductType {
    switch ((raw ?? '').toLowerCase()) {
      case 'consumable':
        return iap.ProductType.CONSUMABLE;
      case 'auto_renewable':
        return iap.ProductType.AUTORENEWABLE;
      case 'non_consumable':
        return iap.ProductType.NONCONSUMABLE;
      case 'non_renewable':
      default:
        return iap.ProductType.NONRENEWABLE;
    }
  }

  private mapError(err: BusinessError): IapReply {
    const code = typeof err?.code === 'number' ? err.code : undefined;
    const message = err?.message ?? 'IAP error';
    if (code === iap.IAPErrorCode.USER_CANCELED) {
      return { status: 'cancelled', code: code, message: message };
    }
    if (code === iap.IAPErrorCode.PRODUCT_OWNED) {
      return { status: 'already_owned', code: code, message: message };
    }
    if (code === iap.IAPErrorCode.ACCOUNT_NOT_LOGGED_IN) {
      return { status: 'not_logged_in', code: code, message: message };
    }
    return { status: 'failed', code: code, message: message };
  }

  private reply(requestId: number, payload: IapReply): void {
    if (this.disposed) {
      return;
    }
    StarIapResult(requestId, JSON.stringify(payload));
  }
}
