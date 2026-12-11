// SPDX-License-Identifier: GPL-3.0-or-later
package com.rs.net;

import com.rs.lib.io.InputStream;
import com.rs.lib.net.Decoder;
import com.rs.lib.net.Session;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.channel.*;
import io.netty.channel.group.DefaultChannelGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.util.concurrent.GlobalEventExecutor;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Address-aware single-player transport for pinned Core 2.0.6.
 * Core's listener binds a wildcard in its constructor and cannot be reused safely.
 * Keep Session/Decoder's existing buffer and consumed-offset contract.
 */
public final class LoopbackServer implements AutoCloseable {
    private final EventLoopGroup boss = new NioEventLoopGroup(1);
    private final EventLoopGroup workers = new NioEventLoopGroup(2);
    private final DefaultChannelGroup channels = new DefaultChannelGroup(GlobalEventExecutor.INSTANCE);
    private final Channel listener;
    private static final int MAX_PENDING_BYTES = 1 << 20;

    public LoopbackServer(int port, Supplier<? extends Decoder> decoders) throws Exception {
        try {
            listener = new ServerBootstrap().group(boss, workers)
                .channel(NioServerSocketChannel.class)
                .option(ChannelOption.SO_REUSEADDR, false)
                .childOption(ChannelOption.TCP_NODELAY, true)
                .childOption(ChannelOption.SO_KEEPALIVE, true)
                .childHandler(new ChannelInitializer<SocketChannel>() {
                    @Override protected void initChannel(SocketChannel channel) {
                        channels.add(channel);
                        channel.pipeline().addLast(new SimpleChannelInboundHandler<ByteBuf>() {
                            private Session session;
                            @Override public void channelActive(ChannelHandlerContext context) {
                                session = new Session(context.channel(), decoders.get());
                            }
                            @Override protected void channelRead0(ChannelHandlerContext context, ByteBuf incoming) {
                                if (session == null || session.getDecoder() == null) return;
                                int remaining = session.buffer.length - session.bufferOffset;
                                if (remaining < 0 || incoming.readableBytes() > MAX_PENDING_BYTES - remaining) {
                                    context.close();
                                    return;
                                }
                                byte[] combined = new byte[remaining + incoming.readableBytes()];
                                System.arraycopy(session.buffer, session.bufferOffset, combined, 0, remaining);
                                incoming.readBytes(combined, remaining, combined.length - remaining);
                                session.buffer = combined;
                                session.bufferOffset = session.getDecoder()._decode(new InputStream(combined));
                                if (session.bufferOffset < 0) {
                                    session.buffer = new byte[0];
                                    session.bufferOffset = 0;
                                } else if (session.bufferOffset > combined.length) {
                                    context.close();
                                }
                            }
                            @Override public void exceptionCaught(ChannelHandlerContext context, Throwable error) {
                                context.close();
                            }
                        });
                    }
                }).bind(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127,0,0,1}), port))
                .sync().channel();
            channels.add(listener);
        } catch (Throwable failure) {
            close();
            throw failure;
        }
    }

    public InetSocketAddress localAddress() { return (InetSocketAddress) listener.localAddress(); }

    @Override public void close() {
        channels.close().awaitUninterruptibly();
        boss.shutdownGracefully(0, 5, TimeUnit.SECONDS).awaitUninterruptibly();
        workers.shutdownGracefully(0, 5, TimeUnit.SECONDS).awaitUninterruptibly();
    }
}
