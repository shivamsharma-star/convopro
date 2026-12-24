package com.softmax.convo.websocket;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class WsPayload {

    private String action;   // SEND, EDIT, DELETE, REACTION
    private Object payload;  // actual data
}






//package com.softmax.convo.websocket;
//
//import lombok.Data;
//import java.util.Map;
//
//@Data
//public class WsPayload {
//    private WsActionType action;
//    private Map<String, Object> payload;
//}
